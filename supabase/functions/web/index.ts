// Serves the interactive Atlas bulk upload page.
//
// Open https://<project-ref>.supabase.co/functions/v1/web in a browser, or use
// the Bulk upload button in the Android admin panel. The page asks for the
// admin password, then talks to the `admin` and `upload` edge functions.
//
// Deploy: supabase functions deploy web --no-verify-jwt

const PAGE = String.raw`<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Atlas Bulk Upload</title>
<style>
  :root { color-scheme: dark; }
  * { box-sizing: border-box; }
  body { margin: 0; background: #06080d; color: #f2ecdf; font-family: system-ui, -apple-system, Segoe UI, Roboto, sans-serif; line-height: 1.45; }
  header { padding: 18px 16px 6px; max-width: 920px; margin: 0 auto; }
  header h1 { margin: 0; font-size: 22px; font-weight: 600; letter-spacing: 0.2px; }
  header p { margin: 4px 0 0; color: #9a9488; font-size: 13px; }
  main { max-width: 920px; margin: 0 auto; padding: 10px 16px 48px; }
  .card { background: rgba(22, 26, 36, 0.86); border: 1px solid rgba(255,255,255,0.1); border-radius: 18px; padding: 16px; margin-top: 14px; }
  h2 { font-size: 16px; margin: 0 0 8px; font-weight: 600; }
  p { margin: 6px 0; font-size: 13px; color: #b9b3a6; }
  label { display: block; font-size: 12px; color: #a9a396; margin-bottom: 2px; }
  input, select, textarea { width: 100%; background: rgba(255,255,255,0.05); border: 1px solid rgba(255,255,255,0.16); border-radius: 10px; color: #f2ecdf; padding: 9px 10px; font: inherit; font-size: 14px; }
  textarea { resize: vertical; }
  input:focus, select:focus, textarea:focus { outline: none; border-color: #d9c7a3; }
  .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(190px, 1fr)); gap: 10px; margin-top: 8px; }
  .row { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; margin-top: 10px; }
  button, .filebtn { background: #d9c7a3; color: #14110b; border: 0; border-radius: 999px; padding: 10px 16px; font: inherit; font-size: 14px; font-weight: 600; cursor: pointer; display: inline-flex; align-items: center; gap: 6px; }
  button.ghost, .filebtn.ghost { background: rgba(255,255,255,0.08); color: #f2ecdf; border: 1px solid rgba(255,255,255,0.18); }
  button:disabled { opacity: 0.5; cursor: default; }
  .msg { min-height: 18px; margin-top: 8px; font-size: 13px; color: #d9c7a3; }
  .msg.err { color: #ff8f8f; }
  .group { border: 1px solid rgba(255,255,255,0.12); border-radius: 14px; padding: 12px; margin-top: 12px; background: rgba(255,255,255,0.03); }
  .ghead { display: flex; justify-content: space-between; gap: 8px; align-items: baseline; margin-bottom: 4px; }
  .muted { color: #8e887c; font-size: 12px; }
  .tags { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 8px; }
  .tag { background: rgba(217,199,163,0.12); border: 1px solid rgba(217,199,163,0.22); border-radius: 999px; padding: 3px 9px; font-size: 12px; color: #e3d9c4; }
  .small { font-size: 12px; color: #a9a396; }
  .small input { margin-top: 4px; font-size: 12px; padding: 6px; }
  .log { margin-top: 10px; max-height: 220px; overflow: auto; font-family: ui-monospace, Consolas, monospace; font-size: 12px; color: #a9a396; white-space: pre-wrap; }
  .log div { padding: 1px 0; }
  [hidden] { display: none !important; }
</style>
</head>
<body>
<header>
  <h1>Atlas bulk upload</h1>
  <p>Upload videos and images to Cloudflare R2 and create the catalog rows in one step.</p>
</header>
<main>
  <section id="login" class="card">
    <h2>Admin login</h2>
    <p>Enter the admin panel password.</p>
    <input id="pw" type="password" placeholder="Admin password" autocomplete="current-password">
    <div class="row"><button id="loginBtn">Unlock</button></div>
    <p id="loginMsg" class="msg"></p>
  </section>

  <div id="app" hidden>
    <section class="card">
      <h2>1. Cloudflare R2 settings</h2>
      <p>Create a bucket in Cloudflare R2, turn on public access, then copy the values here. Create an R2 API token with Object Read and Write access.</p>
      <div class="grid">
        <label>Account ID<input id="accountId" placeholder="Cloudflare account ID"></label>
        <label>Bucket name<input id="bucket" placeholder="atlas-media"></label>
        <label>Public base URL<input id="publicBaseUrl" placeholder="https://pub-xxxx.r2.dev"></label>
        <label>Access key ID<input id="accessKeyId"></label>
        <label>Secret access key<input id="secretAccessKey" type="password"></label>
      </div>
      <div class="row">
        <button id="saveR2">Save R2 settings</button>
        <button id="corsBtn" class="ghost">Allow browser uploads</button>
      </div>
      <p class="small">The secret is stored in Supabase and is never shown again. "Allow browser uploads" sets the bucket CORS rule.</p>
      <p id="r2Msg" class="msg"></p>
    </section>

    <section class="card">
      <h2>2. Pick files</h2>
      <p><strong>Folder:</strong> choose a folder with one subfolder per title. Put videos, poster.jpg, backdrop.jpg and an optional info.json inside each subfolder. Video names like S01E02.mp4 become episodes.</p>
      <p><strong>Files:</strong> choose multiple videos. Each video becomes a title. Posters named like the video or "poster.jpg" are matched when possible.</p>
      <div class="row">
        <label class="filebtn">Choose folder<input id="folderInput" type="file" webkitdirectory multiple hidden></label>
        <label class="filebtn ghost">Choose files<input id="filesInput" type="file" multiple accept="video/*,image/*,.mp4,.m3u8,.ts,.mpd,.jpg,.jpeg,.png,.webp" hidden></label>
      </div>
      <p id="scanMsg" class="msg"></p>
      <div id="groups"></div>
      <div class="row" id="uploadRow" hidden>
        <button id="uploadBtn">Upload and create titles</button>
      </div>
      <p id="uploadMsg" class="msg"></p>
      <div id="log" class="log"></div>
    </section>
  </div>
</main>
<script>
(function () {
  var API = '/functions/v1/';
  var adminPassword = sessionStorage.getItem('atlas_admin_pw') || '';
  var groups = [];
  var existingItems = null;
  var uploading = false;
  var VIDEO_EXT = /\.(mp4|m4v|mov|webm|mkv|m3u8|ts|mpd|m4s)$/i;
  var IMAGE_EXT = /\.(jpg|jpeg|png|webp|gif)$/i;

  function $(id) { return document.getElementById(id); }
  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c];
    });
  }
  function setMsg(id, text, isError) {
    var el = $(id);
    el.textContent = text || '';
    el.className = 'msg' + (isError ? ' err' : '');
  }
  function logLine(msg) {
    var el = $('log');
    var div = document.createElement('div');
    div.textContent = msg;
    el.appendChild(div);
    el.scrollTop = el.scrollHeight;
  }
  function pad2(n) { return String(n).padStart(2, '0'); }
  function pct(l, t) { return t ? Math.round(l / t * 100) + '%' : ''; }
  function stripExt(n) { return n.replace(/\.[^.]+$/, ''); }
  function extOf(name) { var m = String(name).match(/\.[^.]+$/); return m ? m[0].toLowerCase() : ''; }
  function pretty(n) {
    return stripExt(n).replace(/[._-]+/g, ' ').replace(/\s+/g, ' ').trim()
      .replace(/\b\w/g, function (c) { return c.toUpperCase(); });
  }
  function slugify(s) {
    var t = String(s).toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '');
    return t || 'title';
  }
  function safeName(n) {
    return String(n).replace(/[^A-Za-z0-9._-]+/g, '-').replace(/^-+|-+$/g, '') || 'file';
  }
  function parseEpisode(name) {
    var n = stripExt(name);
    var m = n.match(/s(\d+)[ ._-]*e(\d+)/i);
    if (m) return { season: parseInt(m[1], 10), number: parseInt(m[2], 10) };
    m = n.match(/(?:^|[ ._-])(\d+)x(\d+)(?:$|[ ._-])/i);
    if (m) return { season: parseInt(m[1], 10), number: parseInt(m[2], 10) };
    m = n.match(/(?:^|[ ._-])e(?:p)?(\d+)(?:$|[ ._-])/i);
    if (m) return { season: 1, number: parseInt(m[1], 10) };
    return null;
  }
  function guessFormat(name) {
    if (/\.m3u8$/i.test(name)) return 'HLS';
    if (/\.mpd$/i.test(name)) return 'DASH';
    if (/\.mp4$/i.test(name)) return 'MP4';
    return 'AUTO';
  }

  async function api(action, payload) {
    var res = await fetch(API + 'admin', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'x-admin-password': adminPassword },
      body: JSON.stringify({ action: action, payload: payload || {} })
    });
    var data = null;
    try { data = await res.json(); } catch (e) {}
    if (!data || !data.ok) throw new Error((data && data.error) || ('Request failed (HTTP ' + res.status + ')'));
    return data.data;
  }
  async function uploadApi(action, payload) {
    var res = await fetch(API + 'upload', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'x-admin-password': adminPassword },
      body: JSON.stringify({ action: action, payload: payload || {} })
    });
    var data = null;
    try { data = await res.json(); } catch (e) {}
    if (!data || !data.ok) throw new Error((data && data.error) || ('Upload request failed (HTTP ' + res.status + ')'));
    return data.data;
  }
  function putFile(url, file, onProgress) {
    return new Promise(function (resolve, reject) {
      var xhr = new XMLHttpRequest();
      xhr.open('PUT', url);
      xhr.setRequestHeader('Content-Type', file.type || 'application/octet-stream');
      xhr.upload.onprogress = function (e) {
        if (e.lengthComputable && onProgress) onProgress(e.loaded, e.total);
      };
      xhr.onload = function () {
        if (xhr.status >= 200 && xhr.status < 300) resolve();
        else reject(new Error('R2 upload failed (HTTP ' + xhr.status + ')'));
      };
      xhr.onerror = function () {
        reject(new Error('R2 upload failed. Check the bucket CORS setting.'));
      };
      xhr.send(file);
    });
  }

  async function unlock() {
    adminPassword = $('pw').value.trim();
    if (!adminPassword) { setMsg('loginMsg', 'Enter the admin password.', true); return; }
    setMsg('loginMsg', 'Checking...', false);
    try {
      await api('verify_password', {});
      sessionStorage.setItem('atlas_admin_pw', adminPassword);
      $('login').hidden = true;
      $('app').hidden = false;
      await loadR2();
    } catch (e) {
      adminPassword = '';
      setMsg('loginMsg', e.message, true);
    }
  }

  async function loadR2() {
    try {
      var c = await api('get_r2_config', {});
      $('accountId').value = c.accountId || '';
      $('bucket').value = c.bucket || '';
      $('publicBaseUrl').value = c.publicBaseUrl || '';
      $('accessKeyId').value = c.accessKeyId || '';
      $('secretAccessKey').placeholder = c.hasSecretAccessKey ? 'Saved. Leave blank to keep it.' : 'R2 API token secret';
    } catch (e) {
      setMsg('r2Msg', e.message, true);
    }
  }

  async function saveR2() {
    setMsg('r2Msg', 'Saving...', false);
    try {
      await api('save_r2_config', {
        accountId: $('accountId').value.trim(),
        bucket: $('bucket').value.trim(),
        publicBaseUrl: $('publicBaseUrl').value.trim(),
        accessKeyId: $('accessKeyId').value.trim(),
        secretAccessKey: $('secretAccessKey').value.trim()
      });
      $('secretAccessKey').value = '';
      $('secretAccessKey').placeholder = 'Saved. Leave blank to keep it.';
      setMsg('r2Msg', 'R2 settings saved.', false);
    } catch (e) {
      setMsg('r2Msg', e.message, true);
    }
  }

  async function setupCors() {
    setMsg('r2Msg', 'Setting bucket CORS...', false);
    try {
      await uploadApi('setup_cors', {});
      setMsg('r2Msg', 'Bucket CORS is set. Browser uploads can work now.', false);
    } catch (e) {
      setMsg('r2Msg', e.message, true);
    }
  }

  function newGroup(title, key) {
    return {
      key: key, title: title, category: 'MOVIE', genres: '', synopsis: '', year: '', rating: '',
      poster: null, backdrop: null, videos: [], episodes: []
    };
  }
  function addFileToGroup(g, file, name) {
    if (VIDEO_EXT.test(name)) {
      var ep = parseEpisode(name);
      if (ep) g.episodes.push({ season: ep.season, number: ep.number, title: pretty(name), file: file, name: name });
      else g.videos.push(file);
    } else if (IMAGE_EXT.test(name)) {
      var base = stripExt(name).toLowerCase();
      if (base.indexOf('backdrop') >= 0 || base.indexOf('fanart') >= 0) {
        if (!g.backdrop) g.backdrop = file;
      } else if (base.indexOf('poster') >= 0 || base.indexOf('cover') >= 0 || base.indexOf('folder') >= 0) {
        if (!g.poster) g.poster = file;
      } else if (!g.poster) {
        g.poster = file;
      } else if (!g.backdrop) {
        g.backdrop = file;
      }
    }
  }

  async function scanFileList(fileList) {
    groups = [];
    existingItems = null;
    $('log').innerHTML = '';
    var files = Array.prototype.slice.call(fileList || []);
    if (!files.length) return;
    var folderMode = files.some(function (f) { return (f.webkitRelativePath || '').indexOf('/') >= 0; });

    if (folderMode) {
      var byKey = {};
      files.forEach(function (f) {
        var rel = f.webkitRelativePath || f.name;
        var parts = rel.split('/').filter(Boolean);
        if (parts.length < 3) return;
        var key = parts[1];
        if (!byKey[key]) byKey[key] = newGroup(pretty(key), key);
        addFileToGroup(byKey[key], f, parts[parts.length - 1]);
      });
      groups = Object.keys(byKey).map(function (k) { return byKey[k]; });
    } else {
      var flatMap = {};
      var images = [];
      files.forEach(function (f) {
        var name = f.name;
        if (VIDEO_EXT.test(name)) {
          var key = stripExt(name);
          var g = newGroup(pretty(name), key);
          g.videos.push(f);
          flatMap[key] = g;
        } else if (IMAGE_EXT.test(name)) {
          images.push(f);
        }
      });
      groups = Object.keys(flatMap).map(function (k) { return flatMap[k]; });
      images.forEach(function (img) {
        var base = stripExt(img.name).toLowerCase();
        var matched = false;
        for (var k in flatMap) {
          var g = flatMap[k];
          var lk = k.toLowerCase();
          if (base === lk + '-poster' || base === lk + '_poster' || base === lk + '.poster' || base === 'poster') {
            g.poster = img; matched = true; break;
          }
          if (base === lk + '-backdrop' || base === lk + '_backdrop' || base === lk + '.backdrop' || base === 'backdrop') {
            g.backdrop = img; matched = true; break;
          }
        }
        if (!matched && groups.length === 1) {
          var single = groups[0];
          if (base.indexOf('poster') >= 0 || base.indexOf('cover') >= 0) single.poster = img;
          else if (base.indexOf('backdrop') >= 0 || base.indexOf('fanart') >= 0) single.backdrop = img;
        }
      });
    }

    var infoFiles = files.filter(function (f) { return /(^|\/)info\.json$/i.test(f.webkitRelativePath || f.name); });
    await Promise.all(infoFiles.map(async function (f) {
      var rel = f.webkitRelativePath || f.name;
      var parts = rel.split('/').filter(Boolean);
      var key = parts.length >= 3 ? parts[1] : stripExt(parts[parts.length - 1]);
      var g = groups.find(function (x) { return x.key === key; });
      if (!g) return;
      try {
        var obj = JSON.parse(await f.text());
        if (obj.title) g.title = String(obj.title);
        if (obj.category && /^(ANIME|MOVIE|SERIES|VIDEO)$/i.test(obj.category)) g.category = obj.category.toUpperCase();
        if (Array.isArray(obj.genres)) g.genres = obj.genres.join(', ');
        else if (typeof obj.genres === 'string') g.genres = obj.genres;
        if (obj.synopsis) g.synopsis = String(obj.synopsis);
        if (obj.year != null) g.year = String(obj.year);
        if (obj.rating != null) g.rating = String(obj.rating);
      } catch (e) {}
    }));

    groups.forEach(function (g) {
      if (g.episodes.length > 0 && g.category === 'MOVIE') g.category = 'SERIES';
      g.episodes.sort(function (a, b) { return a.season - b.season || a.number - b.number; });
    });
    renderGroups();
    setMsg('scanMsg', groups.length
      ? ('Found ' + groups.length + ' title' + (groups.length > 1 ? 's' : '') + '. Check the details, then upload.')
      : 'No video files found. Pick a folder with one subfolder per title, or pick video files.', !groups.length);
  }

  function renderGroups() {
    var host = $('groups');
    host.innerHTML = '';
    if (!groups.length) { $('uploadRow').hidden = true; return; }
    groups.forEach(function (g) {
      var card = document.createElement('div');
      card.className = 'group';
      var filesHtml = '';
      if (g.poster) filesHtml += '<span class="tag">Poster: ' + esc(g.poster.name) + '</span>';
      if (g.backdrop) filesHtml += '<span class="tag">Backdrop: ' + esc(g.backdrop.name) + '</span>';
      g.videos.forEach(function (f) { filesHtml += '<span class="tag">Video: ' + esc(f.name) + '</span>'; });
      g.episodes.forEach(function (ep) {
        filesHtml += '<span class="tag">S' + pad2(ep.season) + 'E' + pad2(ep.number) + ': ' + esc(ep.name) + '</span>';
      });
      card.innerHTML =
        '<div class="ghead"><strong>' + esc(g.title) + '</strong><span class="muted">' + esc(g.key) + '</span></div>' +
        '<div class="grid">' +
          '<label>Title<input data-f="title" value="' + esc(g.title) + '"></label>' +
          '<label>Category<select data-f="category">' + ['MOVIE', 'SERIES', 'ANIME', 'VIDEO'].map(function (c) {
            return '<option value="' + c + '"' + (g.category === c ? ' selected' : '') + '>' + c + '</option>';
          }).join('') + '</select></label>' +
          '<label>Year<input data-f="year" value="' + esc(g.year) + '" inputmode="numeric"></label>' +
          '<label>Rating (0-10)<input data-f="rating" value="' + esc(g.rating) + '" inputmode="decimal"></label>' +
          '<label>Genres (comma separated)<input data-f="genres" value="' + esc(g.genres) + '"></label>' +
        '</div>' +
        '<label>Synopsis<textarea data-f="synopsis" rows="2">' + esc(g.synopsis) + '</textarea></label>' +
        '<div class="tags">' + filesHtml + '</div>' +
        '<div class="row">' +
          '<label class="small">Poster image<input type="file" accept="image/*" data-file="poster"></label>' +
          '<label class="small">Backdrop image<input type="file" accept="image/*" data-file="backdrop"></label>' +
        '</div>';
      card.querySelectorAll('[data-f]').forEach(function (el) {
        var field = el.getAttribute('data-f');
        var update = function () { g[field] = el.value; };
        el.addEventListener('input', update);
        el.addEventListener('change', update);
      });
      card.querySelectorAll('[data-file]').forEach(function (el) {
        el.addEventListener('change', function () {
          var f = el.files && el.files[0];
          if (f) g[el.getAttribute('data-file')] = f;
        });
      });
      host.appendChild(card);
    });
    $('uploadRow').hidden = false;
  }

  async function ensureExisting() {
    if (existingItems) return existingItems;
    var data = await api('list_items', {});
    existingItems = {};
    (data.items || []).forEach(function (i) { existingItems[i.id] = i; });
    return existingItems;
  }
  function sourceUrls(item) {
    var urls = {};
    (item.sources || []).forEach(function (s) { urls[s.url] = true; });
    (item.episodes || []).forEach(function (e) {
      (e.sources || []).forEach(function (s) { urls[s.url] = true; });
    });
    return urls;
  }
  async function uploadOne(file, key, onProgress) {
    var presign = await uploadApi('presign', { key: key });
    await putFile(presign.uploadUrl, file, onProgress);
    return presign.publicUrl;
  }

  async function uploadAll() {
    if (uploading) return;
    uploading = true;
    $('uploadBtn').disabled = true;
    setMsg('uploadMsg', 'Uploading...', false);
    var okCount = 0;
    var errors = [];
    try {
      var existing = await ensureExisting();
      var usedIds = {};
      for (var gi = 0; gi < groups.length; gi++) {
        var g = groups[gi];
        var baseId = slugify(g.title);
        var itemId = baseId;
        var n = 2;
        while (usedIds[itemId]) { itemId = baseId + '-' + n; n++; }
        usedIds[itemId] = true;
        try {
          var category = (g.category || 'MOVIE').toUpperCase();
          var episodic = category === 'SERIES' || category === 'ANIME';
          var prev = existing[itemId] || null;
          var knownUrls = prev ? sourceUrls(prev) : {};
          var posterUrl = prev ? (prev.posterUrl || '') : '';
          var backdropUrl = prev ? (prev.backdropUrl || '') : '';
          setMsg('uploadMsg', 'Title ' + (gi + 1) + ' of ' + groups.length + ': ' + g.title, false);

          if (g.poster) {
            logLine('Uploading poster for ' + g.title + '...');
            posterUrl = await uploadOne(g.poster, itemId + '/poster' + extOf(g.poster.name), function (l, t) {
              setMsg('uploadMsg', 'Poster ' + pct(l, t), false);
            });
          }
          if (g.backdrop) {
            logLine('Uploading backdrop for ' + g.title + '...');
            backdropUrl = await uploadOne(g.backdrop, itemId + '/backdrop' + extOf(g.backdrop.name), function (l, t) {
              setMsg('uploadMsg', 'Backdrop ' + pct(l, t), false);
            });
          }

          await api('save_item', {
            id: itemId,
            title: g.title,
            category: category,
            genres: String(g.genres || '').split(',').map(function (x) { return x.trim(); }).filter(Boolean),
            synopsis: g.synopsis || '',
            tagline: null,
            year: g.year ? parseInt(g.year, 10) : null,
            rating: g.rating ? parseFloat(g.rating) : null,
            durationMinutes: null,
            posterUrl: posterUrl || null,
            backdropUrl: backdropUrl || null,
            featured: false,
            sortOrder: 0
          });
          logLine('Saved title ' + g.title + ' (' + itemId + ').');

          if (episodic) {
            var eps = g.episodes.slice();
            if (!eps.length && g.videos.length) {
              g.videos.forEach(function (f, i) {
                eps.push({ season: 1, number: i + 1, title: pretty(f.name), file: f, name: f.name });
              });
            }
            for (var ei = 0; ei < eps.length; ei++) {
              var ep = eps[ei];
              var epId = itemId + '-s' + pad2(ep.season) + 'e' + pad2(ep.number);
              setMsg('uploadMsg', g.title + ': upload S' + pad2(ep.season) + 'E' + pad2(ep.number), false);
              var epUrl = await uploadOne(ep.file, itemId + '/' + epId + extOf(ep.name), function (l, t) {
                setMsg('uploadMsg', g.title + ': ' + ep.name + ' ' + pct(l, t), false);
              });
              logLine('Uploaded ' + ep.name + '.');
              await api('save_episode', {
                id: epId,
                itemId: itemId,
                title: ep.title || ('Episode ' + ep.number),
                season: ep.season,
                number: ep.number,
                synopsis: '',
                durationMinutes: null,
                thumbnailUrl: null
              });
              if (!knownUrls[epUrl]) {
                await api('save_source', {
                  itemId: null,
                  episodeId: epId,
                  url: epUrl,
                  format: guessFormat(ep.name),
                  hostedOnServer: false,
                  label: 'Episode ' + ep.number,
                  sortOrder: 0
                });
                knownUrls[epUrl] = true;
                logLine('Linked source for S' + pad2(ep.season) + 'E' + pad2(ep.number) + '.');
              }
            }
          } else {
            for (var vi = 0; vi < g.videos.length; vi++) {
              var vf = g.videos[vi];
              setMsg('uploadMsg', g.title + ': upload ' + vf.name, false);
              var vUrl = await uploadOne(vf, itemId + '/' + safeName(vf.name), function (l, t) {
                setMsg('uploadMsg', g.title + ': ' + vf.name + ' ' + pct(l, t), false);
              });
              logLine('Uploaded ' + vf.name + '.');
              if (!knownUrls[vUrl]) {
                await api('save_source', {
                  itemId: itemId,
                  episodeId: null,
                  url: vUrl,
                  format: guessFormat(vf.name),
                  hostedOnServer: false,
                  label: null,
                  sortOrder: vi
                });
                knownUrls[vUrl] = true;
                logLine('Linked source for ' + g.title + '.');
              }
            }
          }
          okCount++;
        } catch (e) {
          errors.push(g.title + ': ' + e.message);
          logLine('ERROR ' + g.title + ': ' + e.message);
        }
      }
      existingItems = null;
      setMsg('uploadMsg', 'Finished. ' + okCount + ' title(s) created or updated.' + (errors.length ? ' ' + errors.length + ' failed.' : ''), errors.length > 0);
    } catch (e) {
      setMsg('uploadMsg', e.message, true);
    } finally {
      uploading = false;
      $('uploadBtn').disabled = false;
    }
  }

  $('loginBtn').addEventListener('click', unlock);
  $('pw').addEventListener('keydown', function (e) { if (e.key === 'Enter') unlock(); });
  $('saveR2').addEventListener('click', saveR2);
  $('corsBtn').addEventListener('click', setupCors);
  $('folderInput').addEventListener('change', function (e) { scanFileList(e.target.files); });
  $('filesInput').addEventListener('change', function (e) { scanFileList(e.target.files); });
  $('uploadBtn').addEventListener('click', uploadAll);

  (async function () {
    var saved = sessionStorage.getItem('atlas_admin_pw');
    if (!saved) return;
    adminPassword = saved;
    try {
      await api('verify_password', {});
      $('login').hidden = true;
      $('app').hidden = false;
      await loadR2();
    } catch (e) {
      adminPassword = '';
      sessionStorage.removeItem('atlas_admin_pw');
    }
  })();
})();
</script>
</body>
</html>`;

const HEADERS: Record<string, string> = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type',
  'Access-Control-Allow-Methods': 'GET, OPTIONS',
};

Deno.serve((req: Request): Response => {
  if (req.method === 'OPTIONS') {
    return new Response(null, { status: 204, headers: HEADERS });
  }
  if (req.method !== 'GET') {
    return new Response('Method not allowed', { status: 405, headers: HEADERS });
  }
  return new Response(PAGE, {
    status: 200,
    headers: {
      'Content-Type': 'text/html; charset=utf-8',
      'Cache-Control': 'no-store',
      ...HEADERS,
    },
  });
});
