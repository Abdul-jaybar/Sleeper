# Friends server

Friends run on a small [Supabase](https://supabase.com) project that you own. The app ships without one, so until you do this the Friends tab is hidden in App Store builds and shows sample people in debug builds.

## Set it up

1. Create a Supabase project (the free plan is enough to start).
2. In **SQL Editor**, paste all of `migrations/20261225000000_friends.sql` and run it once.
3. In **Authentication → Sign In / Providers**, turn on **Allow anonymous sign-ins**. Each iPhone gets its own account with no email or password.
4. In **Project Settings → API Keys**, copy the **publishable** key. Never put the secret or `service_role` key in the app.
5. In `project.yml`, set `BACKEND_HOST` to your project's host (like `abcdefgh.supabase.co`, without `https://`) and `BACKEND_KEY` to the publishable key.
6. Run `xcodegen generate` and build. The Friends tab now offers "Turn on Friends".

Before an App Store release with friends on, follow "When friends are on" in [docs/APP_STORE.md](../docs/APP_STORE.md).

## How it stays private

- No table can be read or written directly, even with the publishable key. The app can only call the functions in the migration, and each one checks who is asking.
- You see a night only if you're friends with its owner. Blocking removes the friendship and hides both people from each other.
- The server gets your name, hours this week, streak and whether you're asleep, plus the times, score, snoring minutes and movement chart of nights you post. Videos and sound are never uploaded.
- "Delete my friends account" in Settings removes the account and everything it posted.

## Looking after it

- Reports land in the `reports` table, with a copy of the words that were reported. Look at it in the Table Editor. To remove someone, delete their user under Authentication → Users; everything they posted goes with them. Apple expects reports to be dealt with within 24 hours.
- Supabase limits anonymous sign-ups per hour by default. Turn on its CAPTCHA protection only after adding support for it in the app.

## Tests

`tests/friends.test.mjs` runs the migration in an in-memory Postgres ([PGlite](https://pglite.dev)) and checks the rules above from several people's points of view:

```
npm install --no-save @electric-sql/pglite
node --test supabase/tests/friends.test.mjs
```
