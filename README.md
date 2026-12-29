# Atlas

A native Android video streaming app with a "Frosted Obsidian Glass" look.
Kotlin, Jetpack Compose, AndroidX Media3 (ExoPlayer), Coil, Retrofit + Kotlinx Serialization, Room.

Atlas is a curated, viewer-only catalog. Users can not upload videos or paste links.
Everything on screen comes from one JSON feed that the owner manages.

## What is in this first version

- Obsidian Glass theme (`#141414`, translucent glass panels, hairline light borders, spring press animations).
- Editorial Home screen: full-bleed hero carousel with vertical rail indicators, Continue Watching row, category carousels (Anime, Movies, Series, Videos).
- Search screen: instant local search with category chips and genre chips.
- Details screen: backdrop, synopsis, genre chips, Play / Resume button, My List toggle, episode list for series and anime.
- Custom full-screen Media3 player: play/pause, 10 s seek, scrubber, playback speed, quality selector, audio track selector, subtitle selector, source selector, auto-hide controls, automatic watch-progress saving.
- Library screen: My List and History, stored offline with Room. Progress is saved every ~2 seconds while playing, and on pause, end, app background and screen close.
- Mock catalog feed in `app/src/main/assets/mock_catalog.json` with 19 titles.

## Build

Requirements: JDK 17, Android SDK (platform 35, build-tools 35.0.0), Android Studio or the Gradle wrapper.

```bash
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Catalog feed

Set the feed URL with the Gradle property `atlas.catalogEndpoint` (for example in `gradle.properties` or with `-Patlas.catalogEndpoint=...`):

```properties
atlas.catalogEndpoint=https://<project-ref>.supabase.co/functions/v1/catalog
```

- When the property is empty, Atlas uses the bundled mock feed.
- When the property is set, Atlas fetches the JSON with Retrofit. If the request fails, it falls back to the mock feed.
- The feed is cached in memory for the app session.

### Feed format

```json
{
  "version": 1,
  "title": "Atlas",
  "serverBaseUrl": "https://cdn.example.com/vod/",
  "items": [
    {
      "id": "glass-horizon",
      "title": "The Glass Horizon",
      "category": "MOVIE",
      "genres": ["Sci-Fi", "Thriller"],
      "tagline": "The edge of the map is only the beginning.",
      "synopsis": "A survey pilot charts a coastline that should not exist.",
      "year": 2025,
      "rating": 8.9,
      "durationMinutes": 112,
      "posterUrl": "https://cdn.example.com/posters/glass-horizon.jpg",
      "backdropUrl": "https://cdn.example.com/backdrops/glass-horizon.jpg",
      "featured": true,
      "sources": [
        { "url": "https://cdn.example.com/hls/glass-horizon/master.m3u8", "format": "HLS", "label": "Adaptive" }
      ]
    },
    {
      "id": "obsidian-bureau",
      "title": "The Obsidian Bureau",
      "category": "SERIES",
      "genres": ["Crime", "Mystery"],
      "synopsis": "A unit of archivists reopens the cases nobody wants solved.",
      "year": 2025,
      "rating": 9.0,
      "posterUrl": "https://cdn.example.com/posters/obsidian-bureau.jpg",
      "backdropUrl": "https://cdn.example.com/backdrops/obsidian-bureau.jpg",
      "episodes": [
        {
          "id": "obsidian-bureau-s1e1",
          "title": "Paper Trail",
          "season": 1,
          "number": 1,
          "synopsis": "A routine audit uncovers a file that should not exist.",
          "durationMinutes": 48,
          "thumbnailUrl": "https://cdn.example.com/episodes/ob-s1e1.jpg",
          "sources": [
            { "url": "episodes/obsidian-bureau/s1e1/master.m3u8", "hostedOnServer": true, "format": "HLS", "label": "Adaptive" }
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
- `serverBaseUrl`: base URL for sources with `"hostedOnServer": true`. Their `url` is a path relative to this base, for example `episodes/obsidian-bureau/s1e1/master.m3u8`.
- External direct streams: set `"hostedOnServer": false` (or leave it out) and give the full URL. Atlas accepts `.mp4` (progressive), `.m3u8` (HLS) and `.mpd` (DASH).
- `format`: `MP4`, `HLS`, `DASH` or `AUTO`. `AUTO` reads the format from the URL path.
- More than one entry in a `sources` list adds a Source selector in the player.
- `AUTO` also knows `.m3u8?token=...` style URLs because it ignores the query string.

## Project layout

```
app/src/main/java/com/atlas/stream/
  data/model/        Catalog feed models, stream resolution, playback targets
  data/remote/       Retrofit CatalogApi
  data/local/        Room database: watchlist and history
  data/repository/   CatalogRepository (remote + mock + search), LibraryRepository
  ui/theme/          Obsidian Glass colors, type scale, theme
  ui/components/     GlassPanel, buttons, chips, hero carousel, poster card, bottom bar, states
  ui/home/           Home screen and ViewModel
  ui/search/         Search screen and ViewModel
  ui/details/        Details screen and ViewModel
  ui/library/        Library screen and ViewModel
  ui/player/         Media3 player screen and ViewModel
  ui/navigation/     Routes and NavHost
app/src/main/assets/mock_catalog.json
```

## Notes for the Supabase backend

- Serve the feed from a Supabase Edge Function or a public Storage object. The app expects one GET request that returns the catalog JSON.
- Video files in Supabase Storage work, but Supabase Storage does not transcode to HLS/DASH. For adaptive quality and seeking, host streams on a video service or CDN that gives HLS/DASH URLs, and keep the metadata in Supabase.
- The mock stream URLs point to public test media (Google sample videos, Mux test HLS, Akamai DASH, Apple HLS example) and the images come from picsum.photos. Replace them with your own URLs.
- Viewer accounts, remote watch progress and the admin panel are not part of this first version. Watchlist and history are local only.
