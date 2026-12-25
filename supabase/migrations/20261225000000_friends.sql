-- Sleeper friends: profiles, friend codes, posted nights, reactions, comments and nudges.
--
-- The app never touches a table. Row level security is on with no policies, so the public key can read
-- and write nothing directly; everything goes through the functions below, and each one starts from
-- auth.uid(). To see what a signed-in person can do, read the functions.

create table public.profiles (
  id           uuid primary key references auth.users on delete cascade,
  name         text not null check (char_length(name) between 1 and 24),
  hue          real not null default 0.72 check (hue between 0 and 1),
  code         text not null unique,
  week_hours   real not null default 0 check (week_hours between 0 and 168),
  streak       int  not null default 0 check (streak between 0 and 10000),
  asleep_since timestamptz,
  created_at   timestamptz not null default now()
);

-- One row per pair, smaller id first, so a friendship can't exist twice or one way only.
create table public.friendships (
  a uuid not null references public.profiles on delete cascade,
  b uuid not null references public.profiles on delete cascade,
  created_at timestamptz not null default now(),
  primary key (a, b),
  check (a < b)
);
create index on public.friendships (b);

create table public.friend_requests (
  sender    uuid not null references public.profiles on delete cascade,
  recipient uuid not null references public.profiles on delete cascade,
  created_at timestamptz not null default now(),
  primary key (sender, recipient),
  check (sender <> recipient)
);
create index on public.friend_requests (recipient);

create table public.blocks (
  blocker uuid not null references public.profiles on delete cascade,
  blocked uuid not null references public.profiles on delete cascade,
  created_at timestamptz not null default now(),
  primary key (blocker, blocked)
);

create table public.nights (
  id            uuid primary key,
  owner         uuid not null references public.profiles on delete cascade,
  bedtime       timestamptz not null,
  wake          timestamptz not null,
  score         int  not null check (score between 0 and 100),
  snore_minutes int  not null check (snore_minutes between 0 and 1440),
  movement      real[] not null default '{}' check (coalesce(array_length(movement, 1), 0) <= 120),
  numbers_only  boolean not null default true,
  caption       text not null default '' check (char_length(caption) <= 140),
  created_at    timestamptz not null default now(),
  check (wake > bedtime and wake - bedtime <= interval '24 hours')
);
create index on public.nights (owner, wake desc);

create table public.zzz (
  night  uuid not null references public.nights on delete cascade,
  person uuid not null references public.profiles on delete cascade,
  primary key (night, person)
);

create table public.comments (
  id     uuid primary key default gen_random_uuid(),
  night  uuid not null references public.nights on delete cascade,
  author uuid not null references public.profiles on delete cascade,
  body   text not null check (char_length(body) between 1 and 280),
  created_at timestamptz not null default now()
);
create index on public.comments (night, created_at);

create table public.nudges (
  id        bigint generated always as identity primary key,
  sender    uuid not null references public.profiles on delete cascade,
  recipient uuid not null references public.profiles on delete cascade,
  created_at timestamptz not null default now()
);
create index on public.nudges (recipient, created_at desc);

-- Kept even if the reporter or the reported person deletes their account, so a report can still be read.
create table public.reports (
  id       bigint generated always as identity primary key,
  reporter uuid,
  reported uuid not null,
  night    uuid,
  comment  uuid,
  content  text not null default '',
  reason   text not null check (char_length(reason) <= 280),
  created_at timestamptz not null default now()
);

alter table public.profiles        enable row level security;
alter table public.friendships     enable row level security;
alter table public.friend_requests enable row level security;
alter table public.blocks          enable row level security;
alter table public.nights          enable row level security;
alter table public.zzz             enable row level security;
alter table public.comments        enable row level security;
alter table public.nudges          enable row level security;
alter table public.reports         enable row level security;

revoke all on all tables in schema public from anon, authenticated;

-- ---------- helpers, not callable from the app ----------
create schema if not exists private;
revoke all on schema private from public;

-- Errors raised with P0001 carry a message the app can show as it is.
create function private.me() returns uuid language plpgsql stable security definer set search_path = '' as $$
begin
  if auth.uid() is null then raise exception 'Please sign in again.' using errcode = '28000'; end if;
  if not exists (select 1 from public.profiles where id = auth.uid()) then
    raise exception 'Set up your name first.' using errcode = 'P0001';
  end if;
  return auth.uid();
end $$;

create function private.are_friends(x uuid, y uuid) returns boolean language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.friendships where a = least(x, y) and b = greatest(x, y));
$$;

create function private.is_blocked(x uuid, y uuid) returns boolean language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.blocks where (blocker = x and blocked = y) or (blocker = y and blocked = x));
$$;

-- Letters and digits that can't be mistaken for each other, 8 of them: about 850 billion codes.
create function private.random_code() returns text language sql volatile security definer set search_path = '' as $$
  select string_agg(substr('ABCDEFGHJKMNPQRSTUVWXYZ23456789', 1 + (get_byte(b, i) % 31), 1), '')
  from (select decode(replace(gen_random_uuid()::text, '-', ''), 'hex') as b) r, generate_series(0, 5) i;
$$;

create function private.new_code() returns text language plpgsql volatile security definer set search_path = '' as $$
declare c text;
begin
  loop
    c := left(private.random_code() || private.random_code(), 8);
    exit when not exists (select 1 from public.profiles where code = c);
  end loop;
  return c;
end $$;

/* The owner of a night this person may see: their own, or a friend's. */
create function private.night_owner(p_night uuid, p_me uuid) returns uuid language plpgsql stable security definer set search_path = '' as $$
declare o uuid;
begin
  select owner into o from public.nights where id = p_night;
  if o is null or not (o = p_me or private.are_friends(o, p_me)) then
    raise exception 'That night isn''t available any more.' using errcode = 'P0001';
  end if;
  return o;
end $$;

-- ---------- what the app can call ----------

/* Create or update your own card. Send asleep_since while a night is running, null when it ends. */
create function public.update_me(p_name text, p_hue real, p_week_hours real, p_streak int, p_asleep_since timestamptz default null)
returns void language plpgsql security definer set search_path = '' as $$
declare n text := left(btrim(regexp_replace(coalesce(p_name, ''), '[[:cntrl:]]|\s+', ' ', 'g')), 24);
begin
  if auth.uid() is null then raise exception 'Please sign in again.' using errcode = '28000'; end if;
  if n = '' then raise exception 'Add a name your friends will recognise.' using errcode = 'P0001'; end if;
  insert into public.profiles as p (id, name, hue, code, week_hours, streak, asleep_since)
  values (auth.uid(), n, p_hue, private.new_code(), p_week_hours, p_streak, p_asleep_since)
  on conflict (id) do update set name = excluded.name, hue = excluded.hue, week_hours = excluded.week_hours,
    streak = excluded.streak, asleep_since = excluded.asleep_since;
end $$;

/* Everything the Friends tab shows, in one answer. Times are seconds since 1970. */
create function public.home() returns jsonb language plpgsql stable security definer set search_path = '' as $$
declare me uuid := private.me();
begin
  return jsonb_build_object(
    'me', (select jsonb_build_object('id', id, 'name', name, 'code', code) from public.profiles where id = me),
    'friends', (
      select coalesce(jsonb_agg(jsonb_build_object(
        'id', p.id, 'name', p.name, 'hue', p.hue, 'week_hours', p.week_hours, 'streak', p.streak,
        -- A phone that died mid-night never says it woke up, so stop believing it after 16 hours.
        'asleep', coalesce(p.asleep_since > now() - interval '16 hours', false)) order by p.name), '[]')
      from public.friendships f join public.profiles p on p.id = case when f.a = me then f.b else f.a end
      where me in (f.a, f.b)),
    'requests', (
      select coalesce(jsonb_agg(jsonb_build_object('id', p.id, 'name', p.name, 'hue', p.hue) order by r.created_at), '[]')
      from public.friend_requests r join public.profiles p on p.id = r.sender where r.recipient = me),
    'nudges', (
      select coalesce(jsonb_agg(jsonb_build_object('id', n.id, 'name', p.name) order by n.id), '[]')
      from public.nudges n join public.profiles p on p.id = n.sender
      where n.recipient = me and n.created_at > now() - interval '24 hours' and private.are_friends(n.sender, me)),
    'posts', (
      select coalesce(jsonb_agg(post order by wake desc), '[]') from (
        select n.wake, jsonb_build_object(
          'id', n.id, 'owner', n.owner, 'name', p.name, 'hue', p.hue,
          'bedtime', extract(epoch from n.bedtime), 'wake', extract(epoch from n.wake),
          'score', n.score, 'snore_minutes', n.snore_minutes, 'movement', to_jsonb(n.movement),
          'numbers_only', n.numbers_only, 'caption', n.caption,
          'zzz', (select count(*) from public.zzz z where z.night = n.id),
          'gave_zzz', exists (select 1 from public.zzz z where z.night = n.id and z.person = me),
          'comments', (
            select coalesce(jsonb_agg(jsonb_build_object('id', c.id, 'author', c.author, 'name', cp.name, 'body', c.body) order by c.created_at), '[]')
            from public.comments c join public.profiles cp on cp.id = c.author
            where c.night = n.id and not private.is_blocked(c.author, me))) as post
        from public.nights n join public.profiles p on p.id = n.owner
        where n.wake > now() - interval '14 days' and (n.owner = me or private.are_friends(n.owner, me))
        order by n.wake desc limit 60) recent));
end $$;

/* Ask to be friends by code. If they already asked you, you're friends straight away. */
create function public.add_friend(p_code text) returns text language plpgsql security definer set search_path = '' as $$
declare me uuid := private.me(); them uuid;
begin
  select id into them from public.profiles where code = upper(regexp_replace(coalesce(p_code, ''), '[^A-Za-z0-9]', '', 'g'));
  -- Someone who blocked you looks exactly like a code that doesn't exist.
  if them is null or private.is_blocked(me, them) then raise exception 'No one has that code. Check it and try again.' using errcode = 'P0001'; end if;
  if them = me then raise exception 'That''s your own code. Send it to a friend.' using errcode = 'P0001'; end if;
  if private.are_friends(me, them) then return 'friends'; end if;
  if exists (select 1 from public.friend_requests where sender = them and recipient = me) then
    perform public.answer_request(them, true);
    return 'friends';
  end if;
  if (select count(*) from public.friend_requests where sender = me) >= 50 then
    raise exception 'You have a lot of requests waiting. Give people time to answer.' using errcode = 'P0001';
  end if;
  insert into public.friend_requests (sender, recipient) values (me, them) on conflict do nothing;
  return 'requested';
end $$;

create function public.answer_request(p_from uuid, p_accept boolean) returns void language plpgsql security definer set search_path = '' as $$
declare me uuid := private.me(); found_one boolean;
begin
  delete from public.friend_requests where sender = p_from and recipient = me returning true into found_one;
  if found_one is null then raise exception 'That request isn''t there any more.' using errcode = 'P0001'; end if;
  delete from public.friend_requests where sender = me and recipient = p_from;
  if p_accept then
    insert into public.friendships (a, b) values (least(me, p_from), greatest(me, p_from)) on conflict do nothing;
  end if;
end $$;

create function public.remove_friend(p_user uuid) returns void language plpgsql security definer set search_path = '' as $$
declare me uuid := private.me();
begin
  delete from public.friendships where a = least(me, p_user) and b = greatest(me, p_user);
end $$;

/* Ends the friendship and hides each of you from the other for good. They aren't told. */
create function public.block_person(p_user uuid) returns void language plpgsql security definer set search_path = '' as $$
declare me uuid := private.me();
begin
  if p_user = me then return; end if;
  insert into public.blocks (blocker, blocked) values (me, p_user) on conflict do nothing;
  delete from public.friendships where a = least(me, p_user) and b = greatest(me, p_user);
  delete from public.friend_requests where (sender, recipient) in ((me, p_user), (p_user, me));
end $$;

/* A new code, for when the old one got around. Friends you already have stay. */
create function public.reset_code() returns text language plpgsql security definer set search_path = '' as $$
declare me uuid := private.me(); c text := private.new_code();
begin
  update public.profiles set code = c where id = me;
  return c;
end $$;

create function public.post_night(p_id uuid, p_bedtime timestamptz, p_wake timestamptz, p_score int, p_snore_minutes int,
                                  p_movement real[], p_numbers_only boolean, p_caption text)
returns void language plpgsql security definer set search_path = '' as $$
declare me uuid := private.me(); saved uuid;
begin
  if p_wake > now() + interval '10 minutes' then raise exception 'That night hasn''t finished yet.' using errcode = 'P0001'; end if;
  insert into public.nights as n (id, owner, bedtime, wake, score, snore_minutes, movement, numbers_only, caption)
  values (p_id, me, p_bedtime, p_wake, p_score, p_snore_minutes, p_movement, p_numbers_only, left(btrim(coalesce(p_caption, '')), 140))
  on conflict (id) do update set caption = excluded.caption, numbers_only = excluded.numbers_only where n.owner = me
  returning id into saved;
  if saved is null then raise exception 'That night belongs to someone else.' using errcode = 'P0001'; end if;
end $$;

create function public.delete_night(p_night uuid) returns void language plpgsql security definer set search_path = '' as $$
declare me uuid := private.me();
begin
  delete from public.nights where id = p_night and owner = me;
end $$;

create function public.set_zzz(p_night uuid, p_on boolean) returns void language plpgsql security definer set search_path = '' as $$
declare me uuid := private.me();
begin
  perform private.night_owner(p_night, me);
  if p_on then insert into public.zzz (night, person) values (p_night, me) on conflict do nothing;
  else delete from public.zzz where night = p_night and person = me; end if;
end $$;

create function public.add_comment(p_night uuid, p_body text) returns uuid language plpgsql security definer set search_path = '' as $$
declare me uuid := private.me(); body text := left(btrim(coalesce(p_body, '')), 280); new_id uuid;
begin
  perform private.night_owner(p_night, me);
  if body = '' then raise exception 'Write something first.' using errcode = 'P0001'; end if;
  if (select count(*) from public.comments where author = me and created_at > now() - interval '1 minute') >= 10 then
    raise exception 'Slow down a little.' using errcode = 'P0001';
  end if;
  insert into public.comments (night, author, body) values (p_night, me, body) returning id into new_id;
  return new_id;
end $$;

/* You can remove your own comments, and any comment on your own night. */
create function public.delete_comment(p_comment uuid) returns void language plpgsql security definer set search_path = '' as $$
declare me uuid := private.me();
begin
  delete from public.comments c using public.nights n
  where c.id = p_comment and n.id = c.night and me in (c.author, n.owner);
end $$;

create function public.nudge(p_user uuid) returns void language plpgsql security definer set search_path = '' as $$
declare me uuid := private.me();
begin
  if not private.are_friends(me, p_user) then raise exception 'You can only nudge friends.' using errcode = 'P0001'; end if;
  if exists (select 1 from public.nudges where sender = me and recipient = p_user and created_at > now() - interval '12 hours') then
    raise exception 'You already nudged them today.' using errcode = 'P0001';
  end if;
  insert into public.nudges (sender, recipient) values (me, p_user);
end $$;

/* Report a night, or one comment on it. Keeps a copy of the words, in case they are deleted. */
create function public.report(p_night uuid, p_comment uuid, p_reason text) returns void language plpgsql security definer set search_path = '' as $$
declare me uuid := private.me(); who uuid; words text;
begin
  who := private.night_owner(p_night, me);
  if p_comment is null then select caption into words from public.nights where id = p_night;
  else
    select author, body into who, words from public.comments where id = p_comment and night = p_night;
    if who is null then raise exception 'That comment isn''t there any more.' using errcode = 'P0001'; end if;
  end if;
  insert into public.reports (reporter, reported, night, comment, content, reason)
  values (me, who, p_night, p_comment, words, left(coalesce(p_reason, ''), 280));
end $$;

/* Delete the account and everything it posted. Works even if no profile was ever made. */
create function public.delete_me() returns void language plpgsql security definer set search_path = '' as $$
begin
  if auth.uid() is null then raise exception 'Please sign in again.' using errcode = '28000'; end if;
  delete from auth.users where id = auth.uid();
end $$;

-- Functions are callable by everyone unless told otherwise. Only signed-in people get these, nobody gets the helpers.
revoke all on all functions in schema public, private from public, anon;
grant execute on all functions in schema public to authenticated;
alter default privileges in schema public revoke execute on functions from public;
