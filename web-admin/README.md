# Atlas web admin panel

Standalone web version of the Atlas admin panel. It is a static site (no build step) and is
ready to deploy on Vercel. It uses the same Supabase edge functions as the Android app:

- `admin`: password-protected catalog API (items, episodes, sources, app update settings, storage settings, password)
- `upload`: signed upload URLs for Cloudflare R2, Backblaze B2 and Cloudinary, plus one merged file list from all connected storage

The admin password travels in the `x-admin-password` header. Nothing else is stored on the
computer except the Supabase URL (localStorage) and the admin password for the open tab (sessionStorage).

## Files

```
web-admin/
  index.html      Markup for login, tabs and the Atlas preview player
  styles.css      Obsidian glass theme
  app.js          Catalog management, load-from-URL player, bulk upload, settings
  config.js       Supabase project URL (edit this if your project changes)
  vercel.json     Vercel static config
```

## Deploy with Vercel (dashboard)

1. Push this repository to GitHub.
2. In Vercel: **Add new project** and pick the repository.
3. Set **Root Directory** to `web-admin`.
4. Framework preset: **Other**. Build command: leave empty. Output directory: leave empty (or `.`).
5. Deploy.

If your Supabase project is not `jmcyhjqjzjpswqnbvjbp`, edit `SUPABASE_URL` in `config.js`
before you deploy. You can also change the server URL in the login screen under **Server**.

## Deploy with the Vercel CLI

```bash
cd web-admin
npx vercel --prod
```

## Supabase requirements

Deploy the edge functions once (from the repository root):

```bash
supabase functions deploy admin --no-verify-jwt
supabase functions deploy upload --no-verify-jwt
supabase functions deploy catalog --no-verify-jwt
```

`admin` and `upload` return `Access-Control-Allow-Origin: *`, so the Vercel page can call them
from any domain.

## Features

- **Titles**: list, search, add, edit and delete titles. Manage episodes for series and anime.
  Manage stream sources with format, label and order.
- **Add video**: the top card lists video files from all your connected storage (Cloudflare R2, Backblaze B2 and Cloudinary) in one list (`list_objects` action of the `upload` function). Press **Refresh list**, then press **Use video**. The link, format and label fill in. Files already used by a title show **In catalog**. You can also paste a direct video link from any website (`.mp4`, `.m3u8`, `.mpd`).
  The preview uses an Atlas-styled player: play/pause, 10 s seek, scrubber, volume, speed and
  fullscreen. The stream loads from the source website; every control is Atlas UI. The video
  element has no native browser controls.
- **Required details**: the **Create title** button stays disabled until the video URL and
  every required detail is complete and valid: title, id, category, genres, synopsis, year,
  rating, duration, poster URL and backdrop URL. A checklist shows what is still missing.
  For series and anime, the loaded video becomes episode S01E01.
- **Bulk upload**: picks a folder or loose video files, uploads them to your first connected storage through signed URLs, and creates the catalog rows.
- **App update**: edits the in-app update settings.
- **Storage**: edits Cloudflare R2, Backblaze B2 and Cloudinary settings and sets the R2 bucket CORS rule.
- **Password**: changes the admin password.
