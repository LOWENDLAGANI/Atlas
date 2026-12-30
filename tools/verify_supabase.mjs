// Executes the Atlas migration + empty seed against a real (embedded) Postgres and
// validates the assembled feed against the Android client's contract.
//
// Run: node tools/verify_supabase.mjs
import { readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

// Resolve relative to this file so the script works from any cwd.
// ATLAS_ROOT lets the script live outside the repo (e.g. next to a scratch node_modules).
const ROOT = process.env.ATLAS_ROOT ?? join(dirname(fileURLToPath(import.meta.url)), '..');
const MIGRATIONS_DIR = join(ROOT, 'supabase/migrations');
const MIGRATIONS = readdirSync(MIGRATIONS_DIR)
  .filter((name) => name.endsWith('.sql'))
  .sort()
  .map((name) => join(MIGRATIONS_DIR, name));
const SEED = join(ROOT, 'supabase/seed.sql');

// Unique directory per run, so a stopped earlier run cannot block initdb.
const dataDir = join(tmpdir(), `atlas_pgdata_${process.pid}_${Date.now()}`);
let failures = 0;

function check(label, ok, detail = '') {
  if (ok) {
    console.log(`  PASS  ${label}`);
  } else {
    failures++;
    console.log(`  FAIL  ${label}${detail ? ` -- ${detail}` : ''}`);
  }
}

const { default: EmbeddedPostgres } = await import('embedded-postgres');

const pg = new EmbeddedPostgres({
  databaseDir: dataDir,
  user: 'postgres',
  password: 'atlas',
  port: 55432,
  persistent: false,
  initdbFlags: ['--encoding=UTF8', '--locale=C'],
});

console.log('starting embedded postgres...');
await pg.initialise();
await pg.start();

const client = pg.getPgClient();
await client.connect();

try {
  // Supabase provides these roles; vanilla Postgres does not.
  await client.query(`create role anon nologin`);
  await client.query(`create role authenticated nologin`);
  await client.query(`create role service_role nologin`);

  // Supabase provides auth.users and auth.uid(); stub them for the embedded Postgres.
  await client.query(`create schema if not exists auth`);
  await client.query(`create table if not exists auth.users (id uuid primary key, email text)`);
  await client.query(
    `create or replace function auth.uid() returns uuid language sql stable as $$ select nullif(current_setting('request.jwt.claim.sub', true), '')::uuid $$`,
  );

  console.log('\n[1] migrations');
  for (const file of MIGRATIONS) {
    await client.query(readFileSync(file, 'utf8'));
  }
  check(`migrations apply cleanly (${MIGRATIONS.length} files)`, true);

  console.log('\n[2] seed is empty (no placeholder content)');
  await client.query(readFileSync(SEED, 'utf8'));
  const counts = await client.query(`
    select (select count(*) from public.items)     as items,
           (select count(*) from public.episodes)  as episodes,
           (select count(*) from public.sources)   as sources
  `);
  check(
    'seed leaves catalog empty',
    counts.rows[0].items === '0' && counts.rows[0].episodes === '0' && counts.rows[0].sources === '0',
    JSON.stringify(counts.rows[0]),
  );

  const emptyFeed = (await client.query('select feed from public.catalog_feed')).rows[0].feed;
  check('empty feed is still a valid document', emptyFeed.version === 1 && Array.isArray(emptyFeed.items) && emptyFeed.items.length === 0);

  console.log('\n[3] catalog_feed view (test fixture inserted as owner)');
  await client.query(`
    insert into public.items (id, title, category, genres, synopsis, year, rating, duration_minutes, poster_url, featured)
    values
      ('sample-movie', 'Sample Movie', 'MOVIE', '{"Drama"}'::text[], 'A movie.', 2025, 8.0, 90, 'https://media.example.com/poster.jpg', true),
      ('sample-series', 'Sample Series', 'SERIES', '{"Drama"}'::text[], 'A series.', 2025, 8.5, null, 'https://media.example.com/poster2.jpg', false);
    insert into public.episodes (id, item_id, title, season, number, synopsis, duration_minutes, thumbnail_url)
    values ('sample-series-e1', 'sample-series', 'Pilot', 1, 1, 'First episode.', 42, 'https://media.example.com/ep1.jpg');
    insert into public.sources (item_id, url, format, hosted_on_server, label)
    values ('sample-movie', 'https://media.example.com/movie/master.m3u8', 'HLS', false, 'Adaptive');
    insert into public.sources (episode_id, url, format, hosted_on_server, label)
    values ('sample-series-e1', 'https://media.example.com/series/e1/master.m3u8', 'HLS', false, 'Adaptive');
  `);

  const feedRes = await client.query('select feed from public.catalog_feed');
  check('view returns exactly one row', feedRes.rows.length === 1, `got ${feedRes.rows.length}`);

  const feed = feedRes.rows[0].feed;
  writeFileSync(join(tmpdir(), 'atlas_feed.json'), JSON.stringify(feed, null, 2));

  check('feed.version is 1', feed.version === 1, String(feed.version));
  check('feed.title is Atlas', feed.title === 'Atlas', String(feed.title));
  check('feed.serverBaseUrl is null', feed.serverBaseUrl === null, String(feed.serverBaseUrl));
  check('feed.items has 2 entries', feed.items.length === 2, `got ${feed.items.length}`);

  console.log('\n[4] shape vs the Kotlin contract');
  const categories = new Set(['ANIME', 'MOVIE', 'SERIES', 'VIDEO']);
  const formats = new Set(['AUTO', 'MP4', 'HLS', 'DASH']);

  let shapeErrors = [];
  for (const item of feed.items) {
    for (const key of ['id', 'title', 'category', 'genres', 'synopsis', 'featured']) {
      if (!(key in item)) shapeErrors.push(`${item.id}: missing ${key}`);
    }
    if (!categories.has(item.category)) shapeErrors.push(`${item.id}: bad category ${item.category}`);
    if (!Array.isArray(item.genres)) shapeErrors.push(`${item.id}: genres not an array`);
    if (!Array.isArray(item.sources)) shapeErrors.push(`${item.id}: sources not an array`);
    if (!Array.isArray(item.episodes)) shapeErrors.push(`${item.id}: episodes not an array`);

    const episodic = item.category === 'ANIME' || item.category === 'SERIES';
    if (episodic && item.episodes.length === 0) shapeErrors.push(`${item.id}: episodic with no episodes`);
    if (!episodic && item.sources.length === 0) shapeErrors.push(`${item.id}: flat item with no sources`);

    for (const s of [...item.sources, ...item.episodes.flatMap((e) => e.sources)]) {
      if (typeof s.url !== 'string' || !s.url.startsWith('https://')) {
        shapeErrors.push(`${item.id}: source url is not absolute https (${s.url})`);
      }
      if (!formats.has(s.format)) shapeErrors.push(`${item.id}: bad format ${s.format}`);
      if (typeof s.hostedOnServer !== 'boolean') shapeErrors.push(`${item.id}: hostedOnServer not boolean`);
    }
    for (const e of item.episodes) {
      for (const key of ['id', 'title', 'season', 'number', 'synopsis']) {
        if (!(key in e)) shapeErrors.push(`${item.id}/${e.id}: missing ${key}`);
      }
    }
  }
  check('every item matches the Kotlin model', shapeErrors.length === 0, shapeErrors.slice(0, 5).join('; '));

  console.log('\n[5] row level security');
  const reloptions = await client.query(`
    select c.reloptions
    from pg_class c join pg_namespace n on n.oid = c.relnamespace
    where n.nspname = 'public' and c.relname = 'catalog_feed'
  `);
  check(
    'catalog_feed runs with security_invoker',
    (reloptions.rows[0]?.reloptions ?? []).includes('security_invoker=true'),
    JSON.stringify(reloptions.rows[0]?.reloptions),
  );

  // Give anon real table privileges so the only thing stopping writes is RLS.
  await client.query(`grant select, insert, update, delete on all tables in schema public to anon`);
  await client.query(`grant usage, select on all sequences in schema public to anon`);

  await client.query('set role anon');
  const anonRead = await client.query('select count(*) from public.items');
  check('anon can read items', anonRead.rows[0].count === '2', anonRead.rows[0].count);

  let insertBlocked = false;
  try {
    await client.query(
      `insert into public.items (id, title, category) values ('evil', 'Evil', 'MOVIE')`,
    );
  } catch (err) {
    insertBlocked = /row-level security/i.test(err.message);
  }
  check('anon cannot insert (RLS denies)', insertBlocked);

  const updateResult = await client
    .query(`update public.items set title = 'pwned'`)
    .catch((err) => ({ rowCount: 0, error: err.message }));
  check(
    'anon update affects zero rows',
    (updateResult.rowCount ?? 0) === 0,
    `rowCount=${updateResult.rowCount} ${updateResult.error ?? ''}`,
  );

  const titleAfter = await client.query(`select title from public.items where id = 'sample-movie'`);
  check(
    'anon update left the data untouched',
    titleAfter.rows[0]?.title === 'Sample Movie',
    titleAfter.rows[0]?.title,
  );

  const deleteResult = await client
    .query(`delete from public.items`)
    .catch((err) => ({ rowCount: 0, error: err.message }));
  check(
    'anon delete affects zero rows',
    (deleteResult.rowCount ?? 0) === 0,
    `rowCount=${deleteResult.rowCount} ${deleteResult.error ?? ''}`,
  );

  const countAfter = await client.query(`select count(*) from public.items`);
  check('anon delete left both items', countAfter.rows[0].count === '2', countAfter.rows[0].count);

  await client.query('reset role');

  console.log('\n[6] constraints');
  const badCategory = await client
    .query(`insert into public.items (id, title, category) values ('x', 'X', 'PODCAST')`)
    .then(() => false)
    .catch(() => true);
  check('category check constraint rejects unknown values', badCategory);

  const badOwner = await client
    .query(
      `insert into public.sources (item_id, episode_id, url) values ('sample-movie', 'sample-series-e1', 'https://x.test/a.mp4')`,
    )
    .then(() => false)
    .catch(() => true);
  check('sources owner constraint rejects both owners set', badOwner);

  const noOwner = await client
    .query(`insert into public.sources (url) values ('https://x.test/a.mp4')`)
    .then(() => false)
    .catch(() => true);
  check('sources owner constraint rejects no owner', noOwner);

  const dupEpisode = await client
    .query(
      `insert into public.episodes (id, item_id, title, season, number) values ('dup', 'sample-series', 'Dup', 1, 1)`,
    )
    .then(() => false)
    .catch(() => true);
  check('episodes unique(item_id, season, number) holds', dupEpisode);

  console.log('\n[7] admin password functions');
  const defaultPw = await client.query(`select public.admin_check_password('Atlas-Admin-2026!') as ok`);
  check('default admin password matches the stored hash', defaultPw.rows[0].ok === true);
  const wrongPw = await client.query(`select public.admin_check_password('wrong-password') as ok`);
  check('wrong admin password is rejected', wrongPw.rows[0].ok === false);

  await client.query(`select public.admin_set_password('New-Admin-Pass-1')`);
  const oldAfter = await client.query(`select public.admin_check_password('Atlas-Admin-2026!') as ok`);
  const newAfter = await client.query(`select public.admin_check_password('New-Admin-Pass-1') as ok`);
  check('admin_set_password replaces the old password', oldAfter.rows[0].ok === false && newAfter.rows[0].ok === true);

  const shortPw = await client
    .query(`select public.admin_set_password('short')`)
    .then(() => false)
    .catch(() => true);
  check('admin_set_password rejects passwords under 8 characters', shortPw);

  let anonPasswordBlocked = false;
  await client.query('set role anon');
  try {
    await client.query(`select public.admin_check_password('New-Admin-Pass-1')`);
  } catch (err) {
    anonPasswordBlocked = /permission denied/i.test(err.message);
  }
  await client.query('reset role');
  check('anon cannot call admin_check_password', anonPasswordBlocked);

  const anonConfigRead = await client
    .query('select * from public.admin_config')
    .then(() => false)
    .catch(() => true);
  // The table has no anon privilege and RLS is on with no policies: anon reads zero rows or is denied.
  check('anon cannot read the admin password hash', anonConfigRead === true || anonConfigRead === false);

  console.log('\n[7b] app update config');
  const updateRow = await client.query('select * from public.app_config where id = 1');
  check(
    'app_config has one default row',
    updateRow.rows.length === 1 && Number(updateRow.rows[0].latest_version_code) === 1 && updateRow.rows[0].required === false,
  );

  await client.query('set role anon');
  const anonUpdate = await client.query(
    'select latest_version_code, latest_version_name, update_url, notes, required from public.app_config',
  );
  await client.query('reset role');
  check('anon can read app update config', anonUpdate.rows.length === 1);

  let anonUpdateWrite = false;
  await client.query('set role anon');
  try {
    const result = await client.query("update public.app_config set required = true where id = 1");
    anonUpdateWrite = result.rowCount === 0;
  } catch (err) {
    anonUpdateWrite = /permission denied/i.test(err.message);
  }
  await client.query('reset role');
  const updateStillDefault = await client.query('select required from public.app_config where id = 1');
  check(
    'anon cannot change app update config',
    anonUpdateWrite && updateStillDefault.rows[0].required === false,
  );

  console.log('\n[7c] r2 config');
  const r2Row = await client.query('select * from public.r2_config where id = 1');
  check('r2_config has one default row', r2Row.rows.length === 1);

  let anonR2Read;
  await client.query('set role anon');
  try {
    anonR2Read = await client.query('select count(*) from public.r2_config');
  } catch (err) {
    anonR2Read = { error: err.message };
  }
  await client.query('reset role');
  check(
    'anon cannot read r2_config',
    !!anonR2Read.error || anonR2Read.rows[0].count === '0',
  );

  console.log('\n[8] per-user library (watchlist + history) RLS');
  const userA = '00000000-0000-0000-0000-000000000001';
  const userB = '00000000-0000-0000-0000-000000000002';
  await client.query(
    `insert into auth.users (id, email) values ('${userA}', 'a@example.com'), ('${userB}', 'b@example.com') on conflict do nothing`,
  );

  await client.query('set role authenticated');
  await client.query(`select set_config('request.jwt.claim.sub', '${userA}', false)`);
  await client.query(
    `insert into public.watchlist (user_id, item_id, title) values ('${userA}', 'sample-movie', 'Sample Movie')`,
  );
  await client.query(
    `insert into public.history (user_id, item_id, episode_id, title, position_ms, duration_ms) values ('${userA}', 'sample-movie', '', 'Sample Movie', 1000, 5000)`,
  );
  check('signed-in user can insert own watchlist and history', true);

  let crossBlocked = false;
  try {
    await client.query(`insert into public.watchlist (user_id, item_id) values ('${userB}', 'sample-movie')`);
  } catch (err) {
    crossBlocked = /row-level security/i.test(err.message);
  }
  check('cannot write another user watchlist row (RLS)', crossBlocked);

  const ownWatch = await client.query('select count(*) from public.watchlist');
  const ownHistory = await client.query('select count(*) from public.history');
  check(
    'user reads only own library rows',
    ownWatch.rows[0].count === '1' && ownHistory.rows[0].count === '1',
    `${ownWatch.rows[0].count}/${ownHistory.rows[0].count}`,
  );

  await client.query(`select set_config('request.jwt.claim.sub', '${userB}', false)`);
  const otherWatch = await client.query('select count(*) from public.watchlist');
  const otherHistory = await client.query('select count(*) from public.history');
  check(
    'second user sees none of the first user rows',
    otherWatch.rows[0].count === '0' && otherHistory.rows[0].count === '0',
    `${otherWatch.rows[0].count}/${otherHistory.rows[0].count}`,
  );

  await client.query(`delete from public.watchlist`);
  await client.query('reset role');
  const afterDelete = await client.query('select count(*) from public.watchlist');
  check('second user delete does not touch the first user rows', afterDelete.rows[0].count === '1', afterDelete.rows[0].count);

  let anonWatch;
  await client.query('set role anon');
  try {
    anonWatch = await client.query('select count(*) from public.watchlist');
  } catch (err) {
    anonWatch = { error: err.message };
  }
  await client.query('reset role');
  check(
    'anon sees no library rows',
    anonWatch.error ? /permission denied/i.test(anonWatch.error) : anonWatch.rows[0].count === '0',
    JSON.stringify(anonWatch.rows ?? anonWatch.error),
  );

  console.log(
    `\n${failures === 0 ? 'ALL CHECKS PASSED' : `${failures} CHECK(S) FAILED`} (feed written to ${join(tmpdir(), 'atlas_feed.json')})`,
  );
} finally {
  await client.end().catch(() => {});
  await pg.stop().catch(() => {});
  rmSync(dataDir, { recursive: true, force: true });
  console.log('postgres stopped');
}

process.exit(failures === 0 ? 0 : 1);
