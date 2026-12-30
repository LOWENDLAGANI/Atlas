# Atlas Supabase backend

Backend for the Atlas Android app. One public `GET` returns the whole catalog as a single
JSON document; the app reads nothing else from the network unless you build more.

Video files and thumbnails are not stored in Supabase. They live in your Cloudflare R2
bucket with a public domain. Supabase holds only the catalog metadata and the absolute
HTTPS URLs to those files. See the "Content: Cloudflare R2 + Supabase" section in the
top-level [README.md](../README.md).

```
supabase/
├── config.jsonc                              CLI config (catalog + admin: verify_jwt = false)
├── migrations/20261230000000_create_catalog.sql   tables, constraints, RLS, catalog_feed view
├── migrations/20261230000100_admin.sql       admin password hash + check/set functions
├── seed.sql                                  empty seed (the catalog starts with zero titles)
├── functions/catalog/index.ts                GET /functions/v1/catalog
└── functions/admin/index.ts                  POST /functions/v1/admin (admin panel API)
```

## Layout

| Object | Purpose |
|---|---|
| `public.items` | one row per title (movie, video, series, anime) |
| `public.episodes` | episodes for `SERIES` / `ANIME` |
| `public.sources` | playable streams; belongs to an item **or** an episode |
| `public.catalog_feed` | single-row view that assembles the nested JSON document |
| `functions/catalog` | returns the view's document over HTTP |
| `public.admin_config` | single row: bcrypt hash of the admin panel password (no anon access) |
| `functions/admin` | password-protected create/update/delete of items, episodes and sources |
| `public.watchlist` | per-user My List; RLS keeps each user to their own rows |
| `public.history` | per-user watch progress; RLS keeps each user to their own rows |

The app's contract lives in
`app/src/main/java/com/atlas/stream/data/model/Catalog.kt` — the view's JSON keys match those
`@Serializable` fields exactly.

## Deploy

```bash
supabase link --project-ref <your-project-ref>
supabase db push                                   # migrations + empty seed
supabase functions deploy catalog --no-verify-jwt  # public read, no viewer token
supabase functions deploy admin --no-verify-jwt    # password-protected admin API
```

Then point the app at it:

```properties
# gradle.properties
atlas.catalogEndpoint=https://<your-project-ref>.supabase.co/functions/v1/catalog
```

`--no-verify-jwt` matters: the Android client sends no `Authorization` header (see
`CatalogApi.kt`), so a JWT-protected function would return 401. The app has no bundled
fallback catalog, so it would show its error state.

## Run locally

Requires Docker.

```bash
supabase start
supabase db reset          # applies migrations, then seed.sql
supabase functions serve catalog --no-verify-jwt
curl http://127.0.0.1:54321/functions/v1/catalog | head -c 400
```

Local endpoint for the app is `http://10.0.2.2:54321/functions/v1/catalog` from an emulator.
Debug builds allow cleartext HTTP for this; release builds do not.

## Managing the catalog

The tables are the source of truth. The app is viewer-only, so RLS grants `anon` and
`authenticated` **select only** — no insert/update/delete policy exists, which means an
anonymous request can never mutate the catalog directly.

### Admin panel in the app

The app has a hidden admin panel:

1. Open **Library** and tap the info icon to open the **About** page.
2. Tap the Atlas logo 10 times. Nothing changes before the 10th tap.
3. Enter the admin password. It is checked on the server against the bcrypt hash in
   `public.admin_config`.
4. The admin panel opens. There you can add, edit and delete titles, episodes and
   sources, and change the admin password.

The first password is set by `migrations/20261230000100_admin.sql` (default:
`Atlas-Admin-2026!`). **Change it in the admin panel right away** (lock icon on the
top bar). The password is sent in the `x-admin-password` header to the `admin` edge
function; the function runs with the service role, so no write policy is needed.

You can also still edit rows with the service role (Supabase Studio, `psql`, or
`supabase db` commands).

Add a new video:

1. Encode the video as MP4, or as HLS/DASH with ffmpeg or another encoder. R2 does not
   transcode.
2. Upload the files to your R2 bucket (dashboard, or `node tools/r2_upload.mjs <file> <key>`)
   and note the public URL under your R2 domain.
3. Insert the `items` row, optional `episodes` rows, and `sources` rows with the full URL
   (for example `https://media.example.com/movies/my-movie/master.m3u8`),
   `format = 'HLS'` (or `MP4` / `DASH`) and `hosted_on_server = false`.

After editing, the feed updates immediately; responses are cached for 5 minutes
(`Cache-Control: public, max-age=300`).

`seed.sql` is intentionally empty. It only clears the catalog tables (`truncate`) and ships
no placeholder titles or third-party test media.

## Verifying

Two scripts check the backend without Docker:

```bash
cd tools && npm install     # embedded-postgres, for the DB checks
cd ..

# Applies the migration + seed to an embedded Postgres, inserts a small test fixture,
# and validates the view output against the Kotlin contract, RLS, and constraints.
node tools/verify_supabase.mjs

# Runs the function against a mock PostgREST and checks the HTTP contract.
# Needs Deno 2.x on PATH. (Covers the catalog function.)
deno run --config tools/deno.json --allow-net --allow-env --allow-read --allow-write \
  tools/verify_function.ts
```

From `tools/` these are also `npm run verify:db` and `npm run verify:function`.
`verify_supabase.mjs` also writes the assembled feed to `%TEMP%/atlas_feed.json`, which
`verify_function.ts` picks up so the function is exercised against real view output.

## Known limits

- **Streams.** Supabase Storage does not transcode. Videos live in Cloudflare R2, either as
  MP4 files or as HLS/DASH you encoded yourself; Supabase holds metadata only.
- **Accounts.** Users sign in with email + password through Supabase Auth. Watchlist and
  watch history live in `public.watchlist` / `public.history` and sync across devices. The app
  needs the project's public anon key in `gradle.properties` (`atlas.supabaseAnonKey`).
- **Email delivery.** New accounts need a confirmation email when "Confirm email" is on in
  Supabase Auth settings. The built-in email sender has strict limits; add your own SMTP
  provider in the Supabase dashboard before many people sign up.
- **Postgres version.** `config.jsonc` targets Postgres 17; the migration and seed are also
  verified against Postgres 19.
