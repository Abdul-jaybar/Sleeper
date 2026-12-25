// Runs the real migration in an in-memory Postgres and checks what one person can and can't do to another.
//   npm install --no-save @electric-sql/pglite && node --test supabase/tests/*.test.mjs
import assert from "node:assert/strict";
import { readdirSync, readFileSync } from "node:fs";
import { beforeEach, test } from "node:test";
import { PGlite } from "@electric-sql/pglite";

const dir = new URL("../migrations/", import.meta.url);
const migration = readdirSync(dir).sort().map((f) => readFileSync(new URL(f, dir), "utf8")).join("\n");
// The parts of Supabase the migration relies on.
const supabase = `
  create role anon; create role authenticated;
  create schema auth; grant usage on schema auth, public to anon, authenticated;
  create table auth.users (id uuid primary key);
  create function auth.uid() returns uuid language sql stable as $$ select nullif(current_setting('app.uid', true), '')::uuid $$;`;

const ids = { maya: 1, sam: 2, leo: 3, nobody: 4 };
const uid = (who) => `00000000-0000-4000-8000-00000000000${ids[who]}`;
const night = (n) => `11111111-0000-4000-8000-00000000000${n}`;
let db;

/** Run a query the way the app would: as a signed-in person, with only that role's rights. */
async function as(who, sql, params = []) {
  await db.exec(`reset role; select set_config('app.uid', '${who ? uid(who) : ""}', false); set role ${who ? "authenticated" : "anon"};`);
  try { return (await db.query(sql, params)).rows; } finally { await db.exec("reset role"); }
}
const call = async (who, fn, ...args) => (await as(who, `select public.${fn}(${args.map((_, i) => "$" + (i + 1)).join(", ")}) as r`, args))[0].r;
const home = (who) => call(who, "home");
const post = (who, n, extra = {}) => {
  const wake = extra.wake ?? new Date(Date.now() - 3600_000);
  return as(who, "select public.post_night($1, $2, $3, $4, $5, $6, $7, $8)", [night(n), extra.bed ?? new Date(+wake - 8 * 3600_000), wake, extra.score ?? 88, 3, [0.1, 0.2], true, extra.caption ?? "slept"]);
};
const befriend = async (a, b) => { await call(a, "add_friend", (await home(b)).me.code); await call(b, "answer_request", uid(a), true); };

beforeEach(async () => {
  db = new PGlite();
  await db.exec(supabase + migration);
  for (const who of Object.keys(ids)) await db.query("insert into auth.users values ($1)", [uid(who)]);
  for (const who of ["maya", "sam", "leo"]) await call(who, "update_me", who[0].toUpperCase() + who.slice(1), 0.5, 50, 3);
});

test("the app can't touch any table directly, and strangers can't call anything", async () => {
  const { rows } = await db.query("select tablename from pg_tables where schemaname = 'public'");
  assert.equal(rows.length, 9);
  for (const { tablename } of rows) {
    for (const who of ["maya", null]) await assert.rejects(as(who, `select * from public.${tablename}`), /permission denied/);
  }
  await assert.rejects(as(null, "select public.home()"), /permission denied/);
  await assert.rejects(as("maya", "select private.are_friends($1, $1)", [uid("maya")]), /permission denied/);
});

test("every function pins its search path", async () => {
  const { rows } = await db.query("select proname from pg_proc where pronamespace in ('public'::regnamespace, 'private'::regnamespace) and prosecdef and not coalesce(proconfig @> array['search_path=\"\"'], false)");
  assert.deepEqual(rows, []);
});

test("codes are 8 clear characters, unique, and can be replaced", async () => {
  const codes = [];
  for (const who of ["maya", "sam", "leo"]) codes.push((await home(who)).me.code);
  assert.equal(new Set(codes).size, 3);
  for (const c of codes) assert.match(c, /^[A-HJKMNP-Z2-9]{8}$/);
  const fresh = await call("maya", "reset_code");
  assert.notEqual(fresh, codes[0]);
  await assert.rejects(call("sam", "add_friend", codes[0]), /No one has that code/);
});

test("friends need both sides to say yes", async () => {
  const { code } = (await home("sam")).me;
  assert.equal(await call("maya", "add_friend", ` ${code.slice(0, 4).toLowerCase()}-${code.slice(4)} `), "requested");
  assert.equal(await call("maya", "add_friend", code), "requested", "asking twice changes nothing");
  assert.equal((await home("maya")).friends.length, 0);
  assert.deepEqual((await home("sam")).requests.map((r) => r.name), ["Maya"]);
  await assert.rejects(call("leo", "answer_request", uid("maya"), true), /isn't there/);
  await call("sam", "answer_request", uid("maya"), true);
  for (const [me, them] of [["maya", "Sam"], ["sam", "Maya"]]) assert.deepEqual((await home(me)).friends.map((f) => f.name), [them]);
  await assert.rejects(call("maya", "add_friend", (await home("maya")).me.code), /your own code/);
});

test("two people asking each other become friends", async () => {
  await call("maya", "add_friend", (await home("sam")).me.code);
  assert.equal(await call("sam", "add_friend", (await home("maya")).me.code), "friends");
  assert.equal((await home("sam")).requests.length, 0);
});

test("nights are seen by friends only, newest first", async () => {
  await befriend("maya", "sam");
  await post("maya", 1, { wake: new Date(Date.now() - 30 * 3600_000), caption: "older" });
  await post("maya", 2);
  await post("leo", 3);
  assert.deepEqual((await home("sam")).posts.map((p) => p.caption), ["slept", "older"]);
  const p = (await home("sam")).posts[0];
  assert.equal(p.name, "Maya");
  assert.equal(Math.round((p.wake - p.bedtime) / 3600), 8);
  assert.deepEqual((await home("leo")).posts.map((x) => x.name), ["Leo"]);
});

test("strangers can't react to, comment on or report a night by guessing its id", async () => {
  await post("maya", 1);
  await assert.rejects(call("leo", "set_zzz", night(1), true), /isn't available/);
  await assert.rejects(call("leo", "add_comment", night(1), "hi"), /isn't available/);
  await assert.rejects(call("leo", "report", night(1), null, "x"), /isn't available/);
  await assert.rejects(call("leo", "nudge", uid("maya")), /only nudge friends/);
});

test("no one can take over or delete someone else's night", async () => {
  await befriend("maya", "sam");
  await post("maya", 1);
  await assert.rejects(post("sam", 1, { caption: "mine now" }), /someone else/);
  await call("sam", "delete_night", night(1));
  assert.equal((await home("maya")).posts[0].caption, "slept");
  await post("maya", 1, { caption: "edited" });
  assert.equal((await home("sam")).posts[0].caption, "edited");
  await call("maya", "delete_night", night(1));
  assert.equal((await home("sam")).posts.length, 0);
});

test("impossible nights are refused", async () => {
  await assert.rejects(post("maya", 1, { wake: new Date(Date.now() + 3600_000) }), /hasn't finished/);
  await assert.rejects(post("maya", 1, { bed: new Date(Date.now() - 40 * 3600_000) }), /check constraint/);
  await assert.rejects(post("maya", 1, { score: 101 }), /check constraint/);
});

test("reactions count once per person, comments can be removed by their author or the night's owner", async () => {
  await befriend("maya", "sam");
  await post("maya", 1);
  await call("sam", "set_zzz", night(1), true);
  await call("sam", "set_zzz", night(1), true);
  let p = (await home("sam")).posts[0];
  assert.deepEqual([p.zzz, p.gave_zzz], [1, true]);
  assert.equal((await home("maya")).posts[0].gave_zzz, false);
  const c1 = await call("sam", "add_comment", night(1), "  nice  "), c2 = await call("maya", "add_comment", night(1), "thanks");
  await assert.rejects(call("sam", "add_comment", night(1), "   "), /Write something/);
  await call("sam", "delete_comment", c2); // not theirs, not their night
  assert.deepEqual((await home("sam")).posts[0].comments.map((c) => c.body), ["nice", "thanks"]);
  await call("maya", "delete_comment", c1);
  assert.deepEqual((await home("sam")).posts[0].comments.map((c) => c.body), ["thanks"]);
});

test("comments and nudges are rate limited", async () => {
  await befriend("maya", "sam");
  await post("maya", 1);
  for (let i = 0; i < 10; i++) await call("sam", "add_comment", night(1), "c" + i);
  await assert.rejects(call("sam", "add_comment", night(1), "one more"), /Slow down/);
  await call("sam", "nudge", uid("maya"));
  assert.deepEqual((await home("maya")).nudges.map((n) => n.name), ["Sam"]);
  await assert.rejects(call("sam", "nudge", uid("maya")), /already nudged/);
});

test("blocking ends everything, both ways, without saying so", async () => {
  await befriend("maya", "sam"); await befriend("leo", "maya"); await befriend("leo", "sam");
  await post("maya", 1); await post("leo", 3);
  await call("sam", "add_comment", night(3), "from sam");
  await call("maya", "block_person", uid("sam"));
  assert.ok(!(await home("sam")).posts.some((p) => p.name === "Maya"));
  assert.ok(!(await home("maya")).friends.some((f) => f.name === "Sam"));
  assert.deepEqual((await home("maya")).posts.find((p) => p.name === "Leo").comments, [], "hidden on a mutual friend's night too");
  await assert.rejects(call("sam", "add_friend", (await home("maya")).me.code), /No one has that code/);
});

test("removing a friend hides new and old nights", async () => {
  await befriend("maya", "sam");
  await post("maya", 1);
  await call("sam", "remove_friend", uid("maya"));
  assert.equal((await home("sam")).posts.length, 0);
});

test("asleep now ends by itself if the phone never reports waking", async () => {
  await befriend("maya", "sam");
  const asleep = async (hoursAgo) => {
    await call("maya", "update_me", "Maya", 0.5, 50, 3, hoursAgo == null ? null : new Date(Date.now() - hoursAgo * 3600_000));
    return (await home("sam")).friends[0].asleep;
  };
  assert.deepEqual([await asleep(3), await asleep(17), await asleep(null)], [true, false, false]);
});

test("reports keep the words even after they're deleted", async () => {
  await befriend("maya", "sam");
  await post("maya", 1);
  const c = await call("sam", "add_comment", night(1), "something nasty");
  await call("maya", "report", night(1), c, "mean");
  await call("sam", "delete_me");
  const { rows } = await db.query("select reported, content, reason from public.reports");
  assert.deepEqual(rows, [{ reported: uid("sam"), content: "something nasty", reason: "mean" }]);
});

test("deleting an account removes everything it posted", async () => {
  await befriend("maya", "sam");
  await post("maya", 1); await call("maya", "set_zzz", night(1), true); await call("maya", "nudge", uid("sam"));
  await call("maya", "delete_me");
  const h = await home("sam");
  assert.deepEqual([h.friends, h.posts, h.nudges], [[], [], []]);
  await assert.rejects(home("maya"), /Set up your name/);
  await call("nobody", "delete_me"); // never made a profile
});

test("names are tidied and can't be empty", async () => {
  await call("maya", "update_me", "  Maya\n\t the   Great and Terrible Sleeper ", 0.5, 50, 3);
  assert.equal((await home("maya")).me.name, "Maya the Great and Terri");
  await assert.rejects(call("maya", "update_me", " \n ", 0.5, 50, 3), /Add a name/);
});
