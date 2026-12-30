# Atlas

A native Android video streaming app with a "Frosted Obsidian Glass" look.
Kotlin, Jetpack Compose, AndroidX Media3 (ExoPlayer), Coil, Retrofit + Kotlinx Serialization. Accounts and user library use Supabase Auth and PostgREST.

Atlas is a curated, viewer-only catalog. Users can not upload videos or paste links.
Everything on screen comes from one JSON feed that the owner manages.

## What is in this first version

- Obsidian Glass theme (`#141414`, translucent glass panels, hairline light borders, spring press animations).
- Editorial Home screen: full-bleed hero carousel with vertical rail indicators, Continue Watching row, category carousels (Anime, Movies, Series, Videos).
- Search screen: instant local search with category chips and genre chips.
- Details screen: backdrop, synopsis, genre chips, Play / Resume button, My List toggle, episode list for series and anime.
- Custom full-screen Media3 player: play/pause, 10 s seek, scrubber, playback speed, quality selector, audio track selector, subtitle selector, source selector, auto-hide controls, automatic watch-progress saving.
- Email sign-in / sign-up gate through Supabase Auth. The session is kept on the device.
- Library screen: My List and History, stored in Supabase per user (`watchlist` and `history` tables) so they follow the account to any device. Progress is saved while playing, and on pause, end, app background and screen close.

## Build

Requirements: JDK 17, Android SDK (platform 35, build-tools 35.0.0), Android Studio or the Gradle wrapper.

```bash
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

```bash
./gradlew assembleRelease
```

The signed release APK is written to `app/build/outputs/apk/release/app-release.apk`. Release
signing uses the keystore in `keystore/` with credentials from the ignored file
`keystore/keystore.properties` (or the `ATLAS_STORE_PASSWORD` / `ATLAS_KEY_PASSWORD`
environment variables). The same keystore and passwords are stored in the GitHub Actions
secrets, so tagged releases build without extra setup. See
[keystore/README.md](keystore/README.md) and keep a backup of the keystore.

A clean build needs `local.properties` with your SDK path, for example:

```properties
sdk.dir=C\\:\\Users\\you\\AppData\\Local\\Android\\Sdk
```

```bash
./gradlew lintDebug
```

Lint is clean (0 errors; the remaining warnings are dependency-version hints).

## Releases and in-app updates

The app version comes from two Gradle properties in `gradle.properties`:
`atlas.versionName` (for example `1.0.0`) and `atlas.versionCode` (for example `1`).
For local builds, bump these values.

Releases use git tags and GitHub Actions (`.github/workflows/release.yml`):

```bash
git tag v1.0.0
git push origin v1.0.0
```

A tag named `vMAJOR.MINOR.PATCH` sets `versionName = MAJOR.MINOR.PATCH` and
`versionCode = MAJOR*10000 + MINOR*100 + PATCH` (so `v1.2.3` becomes version code `10203`).
The workflow builds the signed release APK and attaches `atlas-v1.2.3.apk` to a GitHub release.

These repository secrets are already configured under **Settings > Secrets and variables > Actions**:

- `ATLAS_KEYSTORE_BASE64`: base64 of the release keystore `.p12`
- `ATLAS_STORE_PASSWORD`: keystore password
- `ATLAS_KEY_PASSWORD`: key password
- `ATLAS_KEY_ALIAS`: key alias (`atlas`)

Replace them only if you rotate the keystore.

The in-app updater checks `public.app_config` in Supabase when the app starts. Open the
admin panel and tap the update icon in the top bar to set the latest version code, version
name, APK or release URL, and notes. Turn on **Required update** to block the app until the
user installs the update; leave it off to let the user skip with **Later**.

Apply the migration and deploy the admin function after updating the backend:

```bash
supabase db push
supabase functions deploy admin --no-verify-jwt
```

## Content: Cloudflare R2 + Supabase

Atlas has no bundled catalog and no placeholder content. The app loads the catalog only from
your Supabase backend, and every video and image URL in that catalog points at media you
store in your own Cloudflare R2 bucket.

- **Videos, HLS/DASH files and images:** Cloudflare R2 (your own bucket and public domain).
- **Catalog metadata:** Supabase tables, served by the `catalog` edge function.
- **App:** needs no change for R2 URLs because every source is an absolute HTTPS URL.

### 1. Prepare the media

R2 stores files as they are; it does not transcode. Use one of these options:

- **Progressive MP4:** upload the `.mp4` file and use its URL with `format = 'MP4'`.
- **HLS or DASH (adaptive quality):** encode first, then upload the whole folder to R2 and
  keep the folder paths. Example with ffmpeg:

  ```bash
  ffmpeg -i input.mp4 -c:v libx264 -c:a aac -hls_time 6 -hls_playlist_type vod \
    -hls_segment_filename "seg_%03d.ts" master.m3u8
  ```

  Then the source URL is `https://media.example.com/movies/my-movie/master.m3u8` and the
  segment URLs are relative to that folder.

### 2. Upload to R2

In the Cloudflare dashboard, open R2, create a bucket, and connect a public URL: either the
bucket's `r2.dev` subdomain (`https://pub-<hash>.r2.dev`) or your own custom domain (for
example `https://media.example.com`). For production, a custom domain is better.

Upload with the dashboard or with the helper script (uses the R2 S3 API):

```bash
R2_ACCOUNT_ID=... R2_ACCESS_KEY_ID=... R2_SECRET_ACCESS_KEY=... \
  R2_BUCKET=atlas-media R2_PUBLIC_BASE_URL=https://media.example.com \
  node tools/r2_upload.mjs ./my-movie.mp4 movies/my-movie.mp4
```

The bucket needs a CORS rule only if you later load it from a web page. The Android player
and Coil load the URLs directly, so no CORS rule is needed.

### Bulk upload from the browser or the app admin panel

Use the interactive upload page instead of adding rows by hand:

- In the app: admin panel > cloud upload icon > **Bulk upload**.
- In a browser on a computer: `https://jmcyhjqjzjpswqnbvjbp.supabase.co/functions/v1/web`

Steps:

1. Unlock with the admin password.
2. Enter the Cloudflare R2 settings once: account ID, bucket name, public base URL (`https://pub-xxxx.r2.dev` or your domain), access key ID, and secret access key. Tap **Save R2 settings**, then **Allow browser uploads** to set the bucket CORS rule.
3. Pick a folder with one subfolder per title, for example:

   ```
   my-library/
     my-movie/
       movie.mp4
       poster.jpg
       backdrop.jpg
       info.json
     my-series/
       poster.jpg
       info.json
       S01E01.mp4
       S01E02.mp4
   ```

   `info.json` is optional. It can hold `title`, `category`, `genres`, `synopsis`, `year` and `rating`. Video names like `S01E02.mp4` become episodes. You can also pick loose video files; each becomes one title.
4. Check the details on the page, then tap **Upload and create titles**. The page uploads the files directly to R2 and creates the item, episode and source rows in Supabase.

Re-running the same upload updates the details and skips duplicate video links. The upload uses short-lived signed URLs from the `upload` edge function, so R2 keys stay in Supabase.

Edge functions used by the page (deploy once):

```bash
supabase functions deploy admin --no-verify-jwt
supabase functions deploy upload --no-verify-jwt
supabase functions deploy web --no-verify-jwt
```

### 3. Add the catalog rows in Supabase

Edit the tables with the service role (Supabase Studio or SQL). Set `hosted_on_server` to
`false` and put the full R2 public URL in `url`:

```sql
-- A movie (or VIDEO): one item row plus one source row per stream.
insert into public.items (id, title, category, genres, synopsis, year, duration_minutes, poster_url, backdrop_url, featured)
values ('my-movie', 'My Movie', 'MOVIE', '{"Drama"}'::text[], 'Synopsis here.', 2026, 98,
        'https://media.example.com/posters/my-movie.jpg',
        'https://media.example.com/backdrops/my-movie.jpg', true);

insert into public.sources (item_id, url, format, hosted_on_server, label, sort_order)
values ('my-movie', 'https://media.example.com/movies/my-movie/master.m3u8', 'HLS', false, 'Adaptive', 0);

-- A SERIES or ANIME: item row, episode rows, then a source row per episode.
insert into public.episodes (id, item_id, title, season, number, synopsis, duration_minutes, thumbnail_url)
values ('my-series-s1e1', 'my-series', 'Pilot', 1, 1, 'First episode.', 42,
        'https://media.example.com/episodes/my-series-s1e1.jpg');

insert into public.sources (episode_id, url, format, hosted_on_server, label, sort_order)
values ('my-series-s1e1', 'https://media.example.com/episodes/my-series/s1e1/master.m3u8', 'HLS', false, 'Adaptive', 0);
```

More than one `sources` row for the same item or episode adds a Source selector in the player.
`format` is `HLS`, `DASH`, `MP4` or `AUTO` (`AUTO` reads the format from the URL path).

### 4. Read the feed

```bash
curl https://<project-ref>.supabase.co/functions/v1/catalog
```

The response is cached for 5 minutes (`Cache-Control: public, max-age=300`).

## Catalog feed

Set the feed URL with the Gradle property `atlas.catalogEndpoint` (in `gradle.properties`, with
`-Patlas.catalogEndpoint=...`, or as an environment value):

```properties
atlas.catalogEndpoint=https://<project-ref>.supabase.co/functions/v1/catalog
```

- Atlas loads the catalog **only** from this endpoint. There is no bundled fallback catalog.
- When the property is empty or the request fails, the app shows its error state with a retry
  button.
- The feed is cached in memory for the app session.
- The request carries **no Authorization header**, so the endpoint must be publicly readable.
- The backend that serves this feed is in [supabase/](supabase/).

### Feed format

```json
{
  "version": 1,
  "title": "Atlas",
  "serverBaseUrl": null,
  "items": [
    {
      "id": "my-movie",
      "title": "My Movie",
      "category": "MOVIE",
      "genres": ["Drama"],
      "tagline": "Optional tagline.",
      "synopsis": "A short synopsis.",
      "year": 2026,
      "rating": 8.4,
      "durationMinutes": 98,
      "posterUrl": "https://media.example.com/posters/my-movie.jpg",
      "backdropUrl": "https://media.example.com/backdrops/my-movie.jpg",
      "featured": true,
      "sources": [
        { "url": "https://media.example.com/movies/my-movie/master.m3u8", "format": "HLS", "label": "Adaptive" }
      ]
    },
    {
      "id": "my-series",
      "title": "My Series",
      "category": "SERIES",
      "genres": ["Crime", "Mystery"],
      "synopsis": "A short synopsis.",
      "year": 2026,
      "rating": 9.0,
      "posterUrl": "https://media.example.com/posters/my-series.jpg",
      "backdropUrl": "https://media.example.com/backdrops/my-series.jpg",
      "episodes": [
        {
          "id": "my-series-s1e1",
          "title": "Pilot",
          "season": 1,
          "number": 1,
          "synopsis": "First episode.",
          "durationMinutes": 42,
          "thumbnailUrl": "https://media.example.com/episodes/my-series-s1e1.jpg",
          "sources": [
            { "url": "https://media.example.com/episodes/my-series/s1e1/master.m3u8", "format": "HLS", "label": "Adaptive" }
          ]
        }
      ]
    }
  ]
}
```

Field notes:

- `category`: `ANIME`, `MOVIE`, `SERIES` or `VIDEO`. Series and anime use `episodes`; movies and videos use `sources`.
- `featured`: true puts the title in the hero carousel. If none is featured, the first three titles are used.
- `serverBaseUrl`: base URL for sources with `"hostedOnServer": true`. Their `url` is a path relative to this base, for example `episodes/my-series/s1e1/master.m3u8`. The view sets it to `null` because all sources use absolute URLs.
- External direct streams: set `"hostedOnServer": false` (or leave it out) and give the full URL. Atlas accepts `.mp4` (progressive), `.m3u8` (HLS) and `.mpd` (DASH).
- `format`: `MP4`, `HLS`, `DASH` or `AUTO`. `AUTO` reads the format from the URL path.
- More than one entry in a `sources` list adds a Source selector in the player.
- `AUTO` also knows `.m3u8?token=...` style URLs because it ignores the query string.

## Project layout

```
app/src/main/java/com/atlas/stream/
  data/model/        Catalog feed models, stream resolution, playback targets
  data/remote/       Retrofit CatalogApi
  data/auth/         Supabase Auth (email + password) and session store
  data/local/        watchlist and history models (backed by Supabase)
  data/repository/   CatalogRepository (remote + search), LibraryRepository
  ui/theme/          Obsidian Glass colors, type scale, theme
  ui/components/     GlassPanel, buttons, chips, hero carousel, poster card, bottom bar, states
  ui/home/           Home screen and ViewModel
  ui/search/         Search screen and ViewModel
  ui/details/        Details screen and ViewModel
  ui/library/        Library screen and ViewModel
  ui/player/         Media3 player screen and ViewModel
  ui/navigation/     Routes and NavHost
keystore/            Local development keystore for release signing (see keystore/README.md)
supabase/            Supabase backend: schema, RLS, catalog_feed view, catalog edge function
tools/               Cloudflare R2 upload helper and backend verification scripts (see supabase/README.md)
```

## Backend (Supabase)

The backend lives in [supabase/](supabase/) — see [supabase/README.md](supabase/README.md) for
the full guide. It is a public `GET` that returns this same catalog document:

```bash
supabase link --project-ref <your-project-ref>
supabase db push                                   # tables + RLS + admin settings + empty seed
supabase functions deploy catalog --no-verify-jwt  # public read
supabase functions deploy admin --no-verify-jwt    # password-protected admin API
```

Then set the endpoint in `gradle.properties`:

```properties
atlas.catalogEndpoint=https://<your-project-ref>.supabase.co/functions/v1/catalog
```

Objects: `items`, `episodes`, `sources` tables plus a `catalog_feed` view that assembles the
nested JSON, served by the `catalog` edge function. RLS grants anonymous **select only**.

- `supabase/seed.sql` is empty: the catalog starts with zero titles. Add yours in the app's admin panel.
- Admin panel: open **Library** > info icon > **About**, tap the logo 10 times, then enter the admin password. The first password is set by `supabase/migrations/20261230000100_admin.sql` (default `Atlas-Admin-2026!`) - change it in the admin panel right away.
- Users sign in with email and password. Watchlist and progress sync through Supabase, protected by row level security (each user sees only their own rows).
- Set `atlas.supabaseAnonKey` in `gradle.properties` to your project's public anon key. It is required for sign-in and library sync.
