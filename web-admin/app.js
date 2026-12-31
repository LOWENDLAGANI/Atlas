/* Atlas web admin panel. Static app: calls the Supabase edge functions
   (`admin` and `upload`) with the admin password in x-admin-password. */
(function () {
  'use strict';

  var DEFAULT_URL = (window.ATLAS_CONFIG && window.ATLAS_CONFIG.SUPABASE_URL) || '';
  var supabaseUrl = (localStorage.getItem('atlas_supabase_url') || DEFAULT_URL).replace(/\/+$/, '');
  var adminPassword = sessionStorage.getItem('atlas_admin_pw') || '';

  var state = {
    items: [],
    activeItemId: null,
    loading: false,
    updateConfig: null,
    r2Objects: [],
    r2Loaded: false,
    urlVideoLoaded: false,
    idEdited: false,
    bulkGroups: [],
    bulkExisting: null,
    bulkUploading: false
  };

  // ---------- Helpers ----------
  function $(id) { return document.getElementById(id); }
  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c];
    });
  }
  function val(id) { var el = $(id); return el ? String(el.value || '').trim() : ''; }
  function checked(id) { var el = $(id); return !!(el && el.checked); }
  function setMsg(id, text, kind) {
    var el = $(id);
    if (!el) return;
    el.textContent = text || '';
    el.className = 'msg' + (kind ? ' ' + kind : '');
  }
  var toastTimer = null;
  function toast(text) {
    var t = $('toast');
    t.textContent = text;
    t.hidden = false;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () { t.hidden = true; }, 2600);
  }
  function isHttpUrl(s) { return /^https?:\/\/\S+$/i.test(String(s || '').trim()); }
  function pad2(n) { return String(n).padStart(2, '0'); }
  function slugify(s) {
    return String(s || '').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '') || 'title';
  }
  function stripExt(n) { return String(n).replace(/\.[^.]+$/, ''); }
  function extOf(n) { var m = String(n).match(/\.[^.]+$/); return m ? m[0].toLowerCase() : ''; }
  function pretty(n) {
    return stripExt(n).replace(/[._-]+/g, ' ').replace(/\s+/g, ' ').trim()
      .replace(/\b\w/g, function (c) { return c.toUpperCase(); });
  }
  function safeName(n) {
    return String(n).replace(/[^A-Za-z0-9._-]+/g, '-').replace(/^-+|-+$/g, '') || 'file';
  }
  function detectFormat(url) {
    var path = String(url || '').split('?')[0].split('#')[0].toLowerCase();
    if (path.endsWith('.m3u8')) return 'HLS';
    if (path.endsWith('.mpd')) return 'DASH';
    return 'MP4';
  }
  function formatTime(sec) {
    if (!isFinite(sec) || sec < 0) sec = 0;
    var s = Math.floor(sec % 60), m = Math.floor(sec / 60) % 60, h = Math.floor(sec / 3600);
    var mm = h > 0 ? pad2(m) : String(m);
    return (h > 0 ? h + ':' : '') + mm + ':' + pad2(s);
  }

  // ---------- API ----------
  function apiBase() { return supabaseUrl + '/functions/v1/'; }
  function post(path, action, payload) {
    return fetch(apiBase() + path, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'x-admin-password': adminPassword },
      body: JSON.stringify({ action: action, payload: payload || {} })
    }).then(function (res) {
      return res.json().catch(function () { return null; }).then(function (data) {
        if (!data || !data.ok) {
          throw new Error((data && data.error) || ('Request failed (HTTP ' + res.status + ')'));
        }
        return data.data;
      });
    });
  }
  function api(action, payload) { return post('admin', action, payload); }
  function uploadApi(action, payload) { return post('upload', action, payload); }

  // ---------- Login ----------
  function unlock() {
    var pw = val('pw');
    if (!pw) { setMsg('loginMsg', 'Enter the admin password.', 'err'); return; }
    supabaseUrl = (val('supabaseUrlInput') || DEFAULT_URL).replace(/\/+$/, '');
    if (!isHttpUrl(supabaseUrl)) { setMsg('loginMsg', 'Server URL must start with http:// or https://', 'err'); return; }
    adminPassword = pw;
    setMsg('loginMsg', 'Checking...', '');
    api('verify_password', {}).then(function () {
      localStorage.setItem('atlas_supabase_url', supabaseUrl);
      sessionStorage.setItem('atlas_admin_pw', adminPassword);
      setMsg('loginMsg', '', '');
      showApp();
    }).catch(function (e) {
      adminPassword = '';
      setMsg('loginMsg', e.message, 'err');
    });
  }

  function showApp() {
    $('loginView').hidden = true;
    $('appView').hidden = false;
    refreshItems();
  }

  function lock() {
    sessionStorage.removeItem('atlas_admin_pw');
    adminPassword = '';
    state.items = [];
    state.activeItemId = null;
    $('appView').hidden = true;
    $('loginView').hidden = false;
    $('pw').value = '';
  }

  // ---------- Tabs ----------
  function switchTab(name) {
    document.querySelectorAll('.tab').forEach(function (b) {
      b.classList.toggle('active', b.getAttribute('data-tab') === name);
    });
    document.querySelectorAll('.tabpane').forEach(function (p) {
      p.hidden = p.id !== 'tab-' + name;
    });
    if (name === 'update') loadUpdateConfig();
    if (name === 'storage') loadStorageConfigs();
    if (name === 'url') loadR2Objects();
  }

  // ---------- Catalog list ----------
  function refreshItems() {
    state.loading = true;
    return api('list_items', {}).then(function (data) {
      state.items = (data && data.items) || [];
      state.loading = false;
      renderTitleList();
      if (state.r2Loaded) renderR2Objects();
      if (state.activeItemId) {
        var exists = state.items.some(function (i) { return i.id === state.activeItemId; });
        if (exists) renderDetail(); else { state.activeItemId = null; renderDetail(); }
      }
    }).catch(function (e) {
      state.loading = false;
      toast(e.message || 'Could not load the catalog');
    });
  }

  function renderTitleList() {
    var host = $('titleList');
    var q = val('searchTitles').toLowerCase();
    var list = state.items.filter(function (i) {
      if (!q) return true;
      return (i.title || '').toLowerCase().indexOf(q) >= 0 || (i.id || '').toLowerCase().indexOf(q) >= 0;
    });
    if (!list.length) {
      host.innerHTML = '<div class="empty">' + (state.items.length ? 'No titles match the search.' : 'No titles yet. Use Load from URL or Add title to create the first item.') + '</div>';
      return;
    }
    host.innerHTML = list.map(function (i) {
      var meta = [i.category, i.year, (i.episodes && i.episodes.length) ? (i.episodes.length + ' episodes') : null, i.featured ? 'Featured' : null]
        .filter(Boolean).join(' · ');
      var thumb = i.posterUrl
        ? '<img class="title-thumb" src="' + esc(i.posterUrl) + '" alt="" onerror="this.style.visibility=\'hidden\'">'
        : '<div class="title-thumb">' + esc((i.title || '?').slice(0, 1).toUpperCase()) + '</div>';
      return '<button class="title-row' + (i.id === state.activeItemId ? ' active' : '') + '" data-item-open="' + esc(i.id) + '">' +
        thumb + '<span class="t-text"><span class="t-name">' + esc(i.title) + '</span><span class="t-meta">' + esc(meta) + '</span></span></button>';
    }).join('');
    host.querySelectorAll('[data-item-open]').forEach(function (el) {
      el.addEventListener('click', function () {
        state.activeItemId = el.getAttribute('data-item-open');
        renderTitleList();
        renderDetail();
      });
    });
  }

  // ---------- Item detail ----------
  function findItem(id) { return state.items.filter(function (i) { return i.id === id; })[0] || null; }

  function renderDetail() {
    var host = $('itemDetail');
    var item = state.activeItemId ? findItem(state.activeItemId) : null;
    if (!item) {
      host.innerHTML = '<div class="empty">Select a title to view its details, episodes and sources.</div>';
      return;
    }
    var episodic = item.category === 'SERIES' || item.category === 'ANIME';
    var meta = [
      item.category, item.year != null ? item.year : null,
      item.rating != null ? ('★ ' + Number(item.rating).toFixed(1)) : null,
      item.durationMinutes != null ? (item.durationMinutes + ' min') : null,
      item.featured ? 'Featured' : null
    ].filter(Boolean).join(' · ');
    var genres = (item.genres || []).map(function (g) { return '<span class="chip">' + esc(g) + '</span>'; }).join('');

    var html = '<div class="detail-head">' +
      (item.posterUrl ? '<img class="detail-poster" src="' + esc(item.posterUrl) + '" alt="Poster">' : '<div class="detail-poster"></div>') +
      '<div class="info">' +
        '<h2>' + esc(item.title) + '</h2>' +
        '<div class="meta">' + esc(meta) + '</div>' +
        (genres ? '<div class="chips">' + genres + '</div>' : '') +
        (item.tagline ? '<p class="hint">' + esc(item.tagline) + '</p>' : '') +
        (item.synopsis ? '<p class="hint">' + esc(item.synopsis) + '</p>' : '') +
        '<div class="id-line">Id: ' + esc(item.id) + '</div>' +
        '<div class="row">' +
          '<button class="btn small ghost" data-act="edit-item">Edit title</button>' +
          '<button class="btn small danger" data-act="delete-item">Delete title</button>' +
        '</div>' +
      '</div>' +
    '</div>';

    if (episodic) {
      var eps = item.episodes || [];
      html += '<div class="section-title"><h3>Episodes (' + eps.length + ')</h3>' +
        '<button class="btn small ghost" data-act="add-episode">+ Add episode</button></div>';
      if (!eps.length) html += '<p class="muted">No episodes yet. Add an episode and a source for each video.</p>';
      eps.forEach(function (ep) {
        html += '<div class="subcard">' +
          '<div class="subcard-head">' +
            '<div><div class="subcard-title">S' + pad2(ep.season) + ' E' + pad2(ep.number) + ' · ' + esc(ep.title) + '</div>' +
            '<div class="subcard-sub">' + (ep.durationMinutes != null ? esc(ep.durationMinutes) + ' min' : '') + '</div></div>' +
            '<div class="source-actions">' +
              '<button class="btn tiny ghost" data-act="edit-episode" data-ep="' + esc(ep.id) + '">Edit</button>' +
              '<button class="btn tiny danger" data-act="delete-episode" data-ep="' + esc(ep.id) + '">Delete</button>' +
            '</div>' +
          '</div>' +
          renderSources(ep.sources || [], { episodeId: ep.id }) +
        '</div>';
      });
    } else {
      html += '<div class="section-title"><h3>Sources (' + (item.sources || []).length + ')</h3></div>';
      html += '<div class="subcard">' + renderSources(item.sources || [], { itemId: item.id }) + '</div>';
    }

    host.innerHTML = html;

    host.querySelectorAll('[data-act]').forEach(function (el) {
      el.addEventListener('click', function () {
        var act = el.getAttribute('data-act');
        var epId = el.getAttribute('data-ep');
        if (act === 'edit-item') openItemEditor(item);
        else if (act === 'delete-item') confirmDeleteItem(item);
        else if (act === 'add-episode') openEpisodeEditor(item, null);
        else if (act === 'edit-episode') openEpisodeEditor(item, (item.episodes || []).filter(function (e) { return e.id === epId; })[0]);
        else if (act === 'delete-episode') confirmDeleteEpisode(item, epId);
        else if (act === 'add-source') {
          openSourceEditor({
            itemId: el.getAttribute('data-for-item') || null,
            episodeId: el.getAttribute('data-for-episode') || null,
            source: { id: 0, url: '', format: 'AUTO', label: '', sortOrder: 0, hostedOnServer: false }
          });
        } else if (act === 'edit-source') {
          var sid = Number(el.getAttribute('data-source'));
          var owner = findSource(item, sid);
          if (owner) openSourceEditor(owner);
        } else if (act === 'delete-source') {
          deleteSource(Number(el.getAttribute('data-source')));
        }
      });
    });
  }

  function renderSources(sources, owner) {
    var html = '';
    if (!sources.length) {
      html += '<p class="muted">No sources yet. Add a video URL to make this playable.</p>';
    }
    sources.forEach(function (s) {
      var label = [s.label, s.format].filter(Boolean).join(' · ');
      html += '<div class="source-row">' +
        '<div class="source-info"><div class="source-label">' + esc(label) + '</div>' +
        '<div class="source-url">' + esc(s.url) + '</div></div>' +
        '<div class="source-actions">' +
          '<button class="btn tiny ghost" data-act="edit-source" data-source="' + esc(s.id) + '">Edit</button>' +
          '<button class="btn tiny danger" data-act="delete-source" data-source="' + esc(s.id) + '">Delete</button>' +
        '</div></div>';
    });
    var attrs = owner.episodeId
      ? ' data-for-episode="' + esc(owner.episodeId) + '"'
      : ' data-for-item="' + esc(owner.itemId) + '"';
    html += '<div class="row"><button class="btn small ghost" data-act="add-source"' + attrs + '>+ Add source</button></div>';
    return html;
  }

  function findSource(item, sourceId) {
    var list = (item.sources || []).concat.apply(item.sources || [], (item.episodes || []).map(function (e) { return e.sources || []; }));
    for (var i = 0; i < list.length; i++) {
      if (Number(list[i].id) === sourceId) {
        return {
          itemId: list[i].episodeId ? null : item.id,
          episodeId: list[i].episodeId || null,
          source: list[i]
        };
      }
    }
    return null;
  }

  // ---------- Modal ----------
  function openModal(html) {
    $('modalRoot').hidden = false;
    $('modalCard').innerHTML = html;
  }
  function closeModal() {
    $('modalRoot').hidden = true;
    $('modalCard').innerHTML = '';
  }
  function modalActions(saveLabel, saveId) {
    return '<div class="row end">' +
      '<button class="btn ghost" data-modal-close>Cancel</button>' +
      '<button class="btn" id="' + saveId + '">' + esc(saveLabel) + '</button>' +
      '</div><p id="modalMsg" class="msg"></p>';
  }
  function bindModalClose() {
    $('modalCard').querySelectorAll('[data-modal-close]').forEach(function (b) {
      b.addEventListener('click', closeModal);
    });
  }

  // ---------- Item editor ----------
  function openItemEditor(item) {
    var isNew = !item.id;
    var it = item || {};
    var cats = ['MOVIE', 'VIDEO', 'SERIES', 'ANIME'];
    openModal(
      '<div class="modal-title">' + (isNew ? 'New title' : 'Edit title') + '</div>' +
      '<div class="grid2">' +
        '<label>Id *<input id="mId" value="' + esc(it.id || '') + '"' + (isNew ? '' : ' disabled') + ' placeholder="my-movie"></label>' +
        '<label>Title *<input id="mTitle" value="' + esc(it.title || '') + '"></label>' +
        '<label>Category *<select id="mCategory">' + cats.map(function (c) {
          return '<option value="' + c + '"' + ((it.category || 'MOVIE') === c ? ' selected' : '') + '>' + c + '</option>';
        }).join('') + '</select></label>' +
        '<label>Genres <span class="sub">comma separated</span><input id="mGenres" value="' + esc((it.genres || []).join(', ')) + '"></label>' +
        '<label>Year<input id="mYear" inputmode="numeric" value="' + esc(it.year != null ? it.year : '') + '"></label>' +
        '<label>Rating <span class="sub">0-10</span><input id="mRating" inputmode="decimal" value="' + esc(it.rating != null ? it.rating : '') + '"></label>' +
        '<label>Duration (min)<input id="mDuration" inputmode="numeric" value="' + esc(it.durationMinutes != null ? it.durationMinutes : '') + '"></label>' +
        '<label>Sort order<input id="mSort" inputmode="numeric" value="' + esc(it.sortOrder != null ? it.sortOrder : 0) + '"></label>' +
      '</div>' +
      '<label>Synopsis<textarea id="mSynopsis" rows="3">' + esc(it.synopsis || '') + '</textarea></label>' +
      '<label>Tagline<input id="mTagline" value="' + esc(it.tagline || '') + '"></label>' +
      '<label>Poster URL<input id="mPoster" value="' + esc(it.posterUrl || '') + '"></label>' +
      '<label>Backdrop URL<input id="mBackdrop" value="' + esc(it.backdropUrl || '') + '"></label>' +
      '<label class="check"><input type="checkbox" id="mFeatured"' + (it.featured ? ' checked' : '') + '> Featured on home</label>' +
      modalActions('Save', 'mSave')
    );
    bindModalClose();
    $('mSave').addEventListener('click', function () {
      var id = val('mId');
      var title = val('mTitle');
      if (!/^[a-z0-9]+(?:-[a-z0-9]+)*$/.test(id)) { setMsg('modalMsg', 'Id must be lowercase letters, numbers and dashes.', 'err'); return; }
      if (!title) { setMsg('modalMsg', 'Title is required.', 'err'); return; }
      var year = val('mYear'), rating = val('mRating'), dur = val('mDuration'), sort = val('mSort');
      if (year && !/^\d+$/.test(year)) { setMsg('modalMsg', 'Year must be a whole number.', 'err'); return; }
      if (rating && (isNaN(Number(rating)) || Number(rating) < 0 || Number(rating) > 10)) { setMsg('modalMsg', 'Rating must be a number from 0 to 10.', 'err'); return; }
      if (dur && (!/^\d+$/.test(dur) || Number(dur) < 1)) { setMsg('modalMsg', 'Duration must be a positive whole number.', 'err'); return; }
      if (sort && !/^-?\d+$/.test(sort)) { setMsg('modalMsg', 'Sort order must be a whole number.', 'err'); return; }
      var payload = {
        id: id, title: title, category: val('mCategory'),
        genres: val('mGenres').split(',').map(function (g) { return g.trim(); }).filter(Boolean),
        synopsis: val('mSynopsis'), tagline: val('mTagline') || null,
        year: year ? Number(year) : null,
        rating: rating !== '' ? Number(rating) : null,
        durationMinutes: dur ? Number(dur) : null,
        posterUrl: val('mPoster') || null,
        backdropUrl: val('mBackdrop') || null,
        featured: checked('mFeatured'),
        sortOrder: sort ? Number(sort) : 0
      };
      $('mSave').disabled = true;
      api('save_item', payload).then(function () {
        closeModal();
        state.activeItemId = id;
        return refreshItems();
      }).then(function () { toast(isNew ? 'Title created' : 'Title saved'); })
        .catch(function (e) { $('mSave').disabled = false; setMsg('modalMsg', e.message, 'err'); });
    });
  }

  function confirmDeleteItem(item) {
    openModal(
      '<div class="modal-title">Delete title?</div>' +
      '<p class="hint">This deletes "' + esc(item.title) + '", its episodes and its sources. This cannot be undone.</p>' +
      modalActions('Delete', 'mDelete')
    );
    bindModalClose();
    $('mDelete').className = 'btn danger';
    $('mDelete').addEventListener('click', function () {
      $('mDelete').disabled = true;
      api('delete_item', { id: item.id }).then(function () {
        closeModal();
        state.activeItemId = null;
        return refreshItems();
      }).then(function () { toast('Title deleted'); })
        .catch(function (e) { $('mDelete').disabled = false; setMsg('modalMsg', e.message, 'err'); });
    });
  }

  // ---------- Episode editor ----------
  function openEpisodeEditor(item, episode) {
    var isNew = !episode;
    var ep = episode || { id: '', title: '', season: 1, number: 1, synopsis: '', durationMinutes: null, thumbnailUrl: null };
    openModal(
      '<div class="modal-title">' + (isNew ? 'New episode' : 'Edit episode') + '</div>' +
      '<label>Episode id *<input id="eId" value="' + esc(ep.id) + '"' + (isNew ? '' : ' disabled') + ' placeholder="my-series-s01e01"></label>' +
      '<label>Title *<input id="eTitle" value="' + esc(ep.title) + '"></label>' +
      '<div class="grid2">' +
        '<label>Season *<input id="eSeason" inputmode="numeric" value="' + esc(ep.season) + '"></label>' +
        '<label>Episode number *<input id="eNumber" inputmode="numeric" value="' + esc(ep.number) + '"></label>' +
      '</div>' +
      '<label>Synopsis<textarea id="eSynopsis" rows="2">' + esc(ep.synopsis || '') + '</textarea></label>' +
      '<label>Duration (min)<input id="eDuration" inputmode="numeric" value="' + esc(ep.durationMinutes != null ? ep.durationMinutes : '') + '"></label>' +
      '<label>Thumbnail URL<input id="eThumb" value="' + esc(ep.thumbnailUrl || '') + '"></label>' +
      modalActions('Save', 'eSave')
    );
    bindModalClose();
    function autoId() {
      if (!isNew) return;
      var s = parseInt(val('eSeason'), 10), n = parseInt(val('eNumber'), 10);
      if (s > 0 && n > 0) $('eId').value = item.id + '-s' + pad2(s) + 'e' + pad2(n);
    }
    $('eSeason').addEventListener('input', autoId);
    $('eNumber').addEventListener('input', autoId);
    autoId();
    $('eSave').addEventListener('click', function () {
      var id = val('eId'), title = val('eTitle');
      var season = val('eSeason'), number = val('eNumber'), dur = val('eDuration');
      if (!/^[a-zA-Z0-9._-]+$/.test(id)) { setMsg('modalMsg', 'Episode id is required (letters, numbers, dashes).', 'err'); return; }
      if (!title) { setMsg('modalMsg', 'Title is required.', 'err'); return; }
      if (!/^\d+$/.test(season) || Number(season) < 1) { setMsg('modalMsg', 'Season must be 1 or more.', 'err'); return; }
      if (!/^\d+$/.test(number) || Number(number) < 1) { setMsg('modalMsg', 'Episode number must be 1 or more.', 'err'); return; }
      if (dur && (!/^\d+$/.test(dur) || Number(dur) < 1)) { setMsg('modalMsg', 'Duration must be a positive whole number.', 'err'); return; }
      $('eSave').disabled = true;
      api('save_episode', {
        id: id, itemId: item.id, title: title,
        season: Number(season), number: Number(number),
        synopsis: val('eSynopsis'),
        durationMinutes: dur ? Number(dur) : null,
        thumbnailUrl: val('eThumb') || null
      }).then(function () {
        closeModal(); return refreshItems();
      }).then(function () { toast('Episode saved'); })
        .catch(function (e) { $('eSave').disabled = false; setMsg('modalMsg', e.message, 'err'); });
    });
  }

  function confirmDeleteEpisode(item, episodeId) {
    openModal(
      '<div class="modal-title">Delete episode?</div>' +
      '<p class="hint">This deletes episode ' + esc(episodeId) + ' and its sources.</p>' +
      modalActions('Delete', 'mDelete')
    );
    bindModalClose();
    $('mDelete').className = 'btn danger';
    $('mDelete').addEventListener('click', function () {
      $('mDelete').disabled = true;
      api('delete_episode', { id: episodeId }).then(function () {
        closeModal(); return refreshItems();
      }).then(function () { toast('Episode deleted'); })
        .catch(function (e) { $('mDelete').disabled = false; setMsg('modalMsg', e.message, 'err'); });
    });
  }

  // ---------- Source editor ----------
  function openSourceEditor(target) {
    var s = target.source || {};
    var isNew = !s.id;
    var formats = ['AUTO', 'MP4', 'HLS', 'DASH'];
    openModal(
      '<div class="modal-title">' + (isNew ? 'New source' : 'Edit source') + '</div>' +
      '<label>Video URL * <span class="sub">direct link from any website</span><textarea id="sUrl" rows="2" placeholder="https://example.com/video.mp4">' + esc(s.url || '') + '</textarea></label>' +
      '<label>Format *<select id="sFormat">' + formats.map(function (f) {
        return '<option value="' + f + '"' + ((s.format || 'AUTO') === f ? ' selected' : '') + '>' + f + '</option>';
      }).join('') + '</select></label>' +
      '<div class="grid2">' +
        '<label>Label <span class="sub">for example 1080p</span><input id="sLabel" value="' + esc(s.label || '') + '"></label>' +
        '<label>Sort order<input id="sSort" inputmode="numeric" value="' + esc(s.sortOrder != null ? s.sortOrder : 0) + '"></label>' +
      '</div>' +
      '<label class="check"><input type="checkbox" id="sHosted"' + (s.hostedOnServer ? ' checked' : '') + '> Hosted on server (relative URL)</label>' +
      modalActions('Save', 'sSave')
    );
    bindModalClose();
    $('sUrl').addEventListener('input', function () {
      if (val('sFormat') === 'AUTO' && isHttpUrl(val('sUrl'))) {
        // Keep AUTO: the app detects the format from the URL path.
      }
    });
    $('sSave').addEventListener('click', function () {
      var url = val('sUrl');
      var sort = val('sSort');
      if (!isHttpUrl(url)) { setMsg('modalMsg', 'Video URL must start with http:// or https://', 'err'); return; }
      if (sort && !/^-?\d+$/.test(sort)) { setMsg('modalMsg', 'Sort order must be a whole number.', 'err'); return; }
      $('sSave').disabled = true;
      api('save_source', {
        id: isNew ? 0 : Number(s.id),
        itemId: target.itemId || null,
        episodeId: target.episodeId || null,
        url: url,
        format: val('sFormat'),
        hostedOnServer: checked('sHosted'),
        label: val('sLabel') || null,
        sortOrder: sort ? Number(sort) : 0
      }).then(function () {
        closeModal(); return refreshItems();
      }).then(function () { toast('Source saved'); })
        .catch(function (e) { $('sSave').disabled = false; setMsg('modalMsg', e.message, 'err'); });
    });
  }

  function deleteSource(id) {
    api('delete_source', { id: id }).then(function () {
      toast('Source deleted');
      return refreshItems();
    }).catch(function (e) { toast(e.message || 'Could not delete source'); });
  }

  // ---------- Atlas player (load video from URL) ----------
  var video = null;
  var hlsInstance = null;
  var dashInstance = null;
  var scriptPromises = {};

  function loadScript(src) {
    if (scriptPromises[src]) return scriptPromises[src];
    scriptPromises[src] = new Promise(function (resolve, reject) {
      var s = document.createElement('script');
      s.src = src;
      s.onload = function () { resolve(); };
      s.onerror = function () { reject(new Error('Could not load the player library. Check your connection.')); };
      document.head.appendChild(s);
    });
    return scriptPromises[src];
  }

  function playerError(text) {
    var el = $('playerError');
    if (!text) { el.hidden = true; el.textContent = ''; return; }
    el.textContent = text;
    el.hidden = false;
  }

  function destroyPreview() {
    if (hlsInstance) { try { hlsInstance.destroy(); } catch (e) {} hlsInstance = null; }
    if (dashInstance) { try { dashInstance.reset(); } catch (e) {} dashInstance = null; }
    if (video) {
      video.pause();
      video.removeAttribute('src');
      try { video.load(); } catch (e) {}
    }
  }

  function updatePlayButton() {
    var playing = video && !video.paused && !video.ended;
    $('playerPlay').textContent = playing ? '❚❚' : '▶';
    $('playerBigPlay').style.display = playing ? 'none' : 'flex';
  }

  function updateTime() {
    if (!video) return;
    var dur = isFinite(video.duration) ? video.duration : 0;
    var cur = video.currentTime || 0;
    $('playerTime').textContent = formatTime(cur) + ' / ' + formatTime(dur);
    if (dur > 0) $('playerSeek').value = String(Math.round((cur / dur) * 1000));
  }

  function loadPreview() {
    var url = val('urlVideoInput');
    if (!isHttpUrl(url)) {
      setMsg('urlLoadMsg', 'Enter a video URL that starts with http:// or https://', 'err');
      return;
    }
    var format = val('urlFormat');
    if (format === 'AUTO') format = detectFormat(url);
    setMsg('urlLoadMsg', 'Loading video from ' + (function () { try { return new URL(url).hostname; } catch (e) { return 'the website'; } })() + '...', '');
    destroyPreview();
    playerError('');
    $('playerWrap').hidden = false;
    $('playerSource').textContent = 'Stream source: ' + url;
    $('playerTitle').textContent = val('dTitle') || 'Atlas preview';
    state.urlVideoLoaded = true;
    updatePlayButton();
    updateTime();

    var start = function () {
      video.controls = false;
      if (format === 'HLS' && !video.canPlayType('application/vnd.apple.mpegurl')) {
        return loadScript('https://cdn.jsdelivr.net/npm/hls.js@1/dist/hls.min.js').then(function () {
          hlsInstance = new window.Hls({ enableWorker: true });
          hlsInstance.on(window.Hls.Events.ERROR, function (evt, data) {
            if (data && data.fatal) {
              playerError('This video could not be loaded from the website. The link may be private, blocked by CORS, or not a direct video file.');
            }
          });
          hlsInstance.loadSource(url);
          hlsInstance.attachMedia(video);
        });
      }
      if (format === 'DASH') {
        return loadScript('https://cdn.jsdelivr.net/npm/dashjs@4/dist/dash.all.min.js').then(function () {
          dashInstance = window.dashjs.MediaPlayer().create();
          dashInstance.initialize(video, url, false);
        });
      }
      if (format === 'HLS') { video.src = url; video.load(); return Promise.resolve(); }
      video.src = url;
      video.load();
      return Promise.resolve();
    };

    start().then(function () {
      var p = video.play();
      if (p && p.catch) p.catch(function () {});
      setMsg('urlLoadMsg', 'Video loaded. Stream loads from the website; controls are Atlas UI.', 'ok');
    }).catch(function (e) {
      playerError(e.message || 'Could not load the video.');
      setMsg('urlLoadMsg', e.message || 'Could not load the video.', 'err');
    });
    updateUrlForm();
  }

  function bindPlayer() {
    video = $('atlasVideo');
    video.addEventListener('play', updatePlayButton);
    video.addEventListener('pause', updatePlayButton);
    video.addEventListener('ended', updatePlayButton);
    video.addEventListener('timeupdate', updateTime);
    video.addEventListener('durationchange', updateTime);
    video.addEventListener('loadedmetadata', function () { playerError(''); updateTime(); });
    video.addEventListener('error', function () {
      if (!video.getAttribute('src') && !hlsInstance && !dashInstance) return;
      playerError('This video could not be loaded from the website. The link may be private, blocked, or not a direct video file.');
    });

    $('playerPlay').addEventListener('click', function () { togglePlay(); });
    $('playerBigPlay').addEventListener('click', function () { togglePlay(); });
    $('playerBack').addEventListener('click', function () { video.currentTime = Math.max(0, video.currentTime - 10); });
    $('playerFwd').addEventListener('click', function () { video.currentTime = Math.min(isFinite(video.duration) ? video.duration : video.currentTime + 10, video.currentTime + 10); });
    $('playerSeek').addEventListener('input', function () {
      if (isFinite(video.duration) && video.duration > 0) {
        video.currentTime = (Number($('playerSeek').value) / 1000) * video.duration;
      }
    });
    $('playerMute').addEventListener('click', function () {
      video.muted = !video.muted;
      $('playerMute').textContent = video.muted || video.volume === 0 ? '🔇' : '🔊';
    });
    $('playerVol').addEventListener('input', function () {
      video.volume = Number($('playerVol').value);
      video.muted = video.volume === 0;
      $('playerMute').textContent = video.muted ? '🔇' : '🔊';
    });
    $('playerSpeed').addEventListener('change', function () {
      video.playbackRate = Number($('playerSpeed').value);
    });
    $('playerFull').addEventListener('click', function () {
      var wrap = $('atlasPlayer');
      if (document.fullscreenElement) { document.exitFullscreen(); }
      else if (wrap.requestFullscreen) { wrap.requestFullscreen(); }
    });
  }

  function togglePlay() {
    if (!video) return;
    if (video.paused || video.ended) {
      var p = video.play();
      if (p && p.catch) p.catch(function () {});
    } else {
      video.pause();
    }
  }

  // ---------- Storage file picker (one list for all storage providers) ----------
  function fmtBytes(n) {
    n = Number(n) || 0;
    if (n >= 1073741824) return (n / 1073741824).toFixed(2) + ' GB';
    if (n >= 1048576) return (n / 1048576).toFixed(1) + ' MB';
    if (n >= 1024) return (n / 1024).toFixed(0) + ' KB';
    return n + ' bytes';
  }

  function catalogSourceUrlSet() {
    var set = {};
    state.items.forEach(function (i) {
      (i.sources || []).forEach(function (s) { set[s.url] = true; });
      (i.episodes || []).forEach(function (e) {
        (e.sources || []).forEach(function (s) { set[s.url] = true; });
      });
    });
    return set;
  }

  function loadR2Objects() {
    if (!adminPassword) return;
    setMsg('r2ListMsg', 'Loading files from storage...', '');
    uploadApi('list_objects', {}).then(function (data) {
      state.r2Objects = (data && data.objects) || [];
      state.r2Loaded = true;
      var errs = (data && data.errors) || [];
      setMsg('r2ListMsg', errs.length ? errs.join(' ') : '', errs.length ? 'err' : '');
      renderR2Objects();
    }).catch(function (e) {
      setMsg('r2ListMsg', e.message || 'Could not list the storage files.', 'err');
    });
  }

  function renderR2Objects() {
    var host = $('r2ObjectList');
    if (!host) return;
    var used = catalogSourceUrlSet();
    var videos = state.r2Objects.filter(function (o) { return VIDEO_EXT.test(o.key); });
    videos.sort(function (a, b) { return String(b.lastModified || '').localeCompare(String(a.lastModified || '')); });
    if (!videos.length) {
      host.innerHTML = '<p class="muted">No video files in storage yet. Upload a video to your storage, then press Refresh list.</p>';
      return;
    }
    host.innerHTML = videos.map(function (o, idx) {
      var inCatalog = !!used[o.publicUrl];
      var sub = fmtBytes(o.size) + (o.lastModified ? ' · ' + String(o.lastModified).slice(0, 10) : '');
      return '<div class="r2-row">' +
        '<div class="r2-name"><div>' + esc(o.key) + '</div><div class="r2-sub">' + esc(sub) + '</div></div>' +
        (inCatalog ? '<span class="badge">In catalog</span>' : '<button class="btn tiny" data-r2="' + idx + '">Use video</button>') +
      '</div>';
    }).join('');
    host.querySelectorAll('[data-r2]').forEach(function (b) {
      b.addEventListener('click', function () {
        var obj = videos[Number(b.getAttribute('data-r2'))];
        if (obj) selectR2Object(obj);
      });
    });
  }

  function selectR2Object(obj) {
    $('urlVideoInput').value = obj.publicUrl;
    $('urlFormat').value = guessFormat(obj.key);
    var base = pretty(obj.key.split('/').pop());
    if (!val('dTitle')) {
      $('dTitle').value = base;
      if (!state.idEdited) $('dId').value = slugify(base);
    }
    if (!val('dSourceLabel')) $('dSourceLabel').value = base;
    updateUrlForm();
    loadPreview();
    var wrap = $('playerWrap');
    if (wrap && wrap.scrollIntoView) wrap.scrollIntoView({ behavior: 'smooth', block: 'center' });
  }

  // ---------- Load from URL: details form ----------
  function readUrlDetails() {
    return {
      title: val('dTitle'),
      id: val('dId'),
      category: val('dCategory'),
      genres: val('dGenres').split(',').map(function (g) { return g.trim(); }).filter(Boolean),
      synopsis: val('dSynopsis'),
      tagline: val('dTagline') || null,
      year: val('dYear'),
      rating: val('dRating'),
      duration: val('dDuration'),
      posterUrl: val('dPoster'),
      backdropUrl: val('dBackdrop'),
      videoUrl: val('urlVideoInput'),
      videoFormat: val('urlFormat'),
      sourceLabel: val('dSourceLabel') || null,
      featured: checked('dFeatured')
    };
  }

  function checkDetails(d) {
    var checks = [];
    function add(label, ok, fieldId) {
      checks.push({ label: label, ok: ok, fieldId: fieldId });
    }
    add('Title', d.title.length > 0, 'dTitle');
    add('Id', /^[a-z0-9]+(?:-[a-z0-9]+)*$/.test(d.id), 'dId');
    add('Category', ['MOVIE', 'VIDEO', 'SERIES', 'ANIME'].indexOf(d.category) >= 0, 'dCategory');
    add('Genres', d.genres.length > 0, 'dGenres');
    add('Synopsis', d.synopsis.length > 0, 'dSynopsis');
    add('Year (1900-2100)', /^\d+$/.test(d.year) && Number(d.year) >= 1900 && Number(d.year) <= 2100, 'dYear');
    add('Rating (0-10)', d.rating !== '' && !isNaN(Number(d.rating)) && Number(d.rating) >= 0 && Number(d.rating) <= 10, 'dRating');
    add('Duration (min)', /^\d+$/.test(d.duration) && Number(d.duration) >= 1, 'dDuration');
    add('Poster URL', isHttpUrl(d.posterUrl), 'dPoster');
    add('Backdrop URL', isHttpUrl(d.backdropUrl), 'dBackdrop');
    add('Video URL', isHttpUrl(d.videoUrl), 'urlVideoInput');
    return checks;
  }

  function updateUrlForm() {
    if (!$('urlChecklist')) return;
    var d = readUrlDetails();
    var checks = checkDetails(d);
    $('urlChecklist').innerHTML = checks.map(function (c) {
      return '<div class="item ' + (c.ok ? 'done' : 'miss') + '">' + (c.ok ? '✓' : '○') + ' ' + esc(c.label) + (c.ok ? '' : ' required') + '</div>';
    }).join('');
    checks.forEach(function (c) {
      var el = $(c.fieldId);
      if (!el) return;
      var touched = el.value.length > 0;
      el.classList.toggle('invalid', !c.ok && (touched || el.getAttribute('data-touched') === '1'));
    });
    var allOk = checks.every(function (c) { return c.ok; });
    $('createFromUrlBtn').disabled = !allOk;

    var episodic = d.category === 'SERIES' || d.category === 'ANIME';
    $('dDurationHint').textContent = episodic ? 'episode 1 runtime, minutes' : 'minutes';

    var posterPrev = $('dPosterPrev');
    if (isHttpUrl(d.posterUrl)) { posterPrev.src = d.posterUrl; posterPrev.classList.add('shown'); }
    else { posterPrev.classList.remove('shown'); posterPrev.removeAttribute('src'); }
    var backdropPrev = $('dBackdropPrev');
    if (isHttpUrl(d.backdropUrl)) { backdropPrev.src = d.backdropUrl; backdropPrev.classList.add('shown'); }
    else { backdropPrev.classList.remove('shown'); backdropPrev.removeAttribute('src'); }

    $('playerTitle').textContent = d.title || 'Atlas preview';
  }

  function bindUrlForm() {
    var fields = ['dTitle', 'dId', 'dCategory', 'dGenres', 'dSynopsis', 'dTagline', 'dYear', 'dRating', 'dDuration', 'dPoster', 'dBackdrop', 'urlVideoInput'];
    fields.forEach(function (id) {
      var el = $(id);
      if (!el) return;
      var ev = (el.tagName === 'SELECT' || el.type === 'checkbox') ? 'change' : 'input';
      el.addEventListener(ev, function () { updateUrlForm(); });
      el.addEventListener('blur', function () { el.setAttribute('data-touched', '1'); updateUrlForm(); });
    });
    $('dFeatured').addEventListener('change', updateUrlForm);

    $('dTitle').addEventListener('input', function () {
      if (!state.idEdited) {
        $('dId').value = val('dTitle') ? slugify(val('dTitle')) : '';
      }
      updateUrlForm();
    });
    $('dId').addEventListener('input', function () {
      state.idEdited = true;
      var clean = val('dId').toLowerCase().replace(/[^a-z0-9-]+/g, '-');
      if (clean !== val('dId')) $('dId').value = clean;
    });

    $('loadUrlBtn').addEventListener('click', loadPreview);
    $('r2ListBtn').addEventListener('click', loadR2Objects);
    $('urlVideoInput').addEventListener('keydown', function (e) {
      if (e.key === 'Enter') loadPreview();
    });
    $('createFromUrlBtn').addEventListener('click', createFromUrl);
    updateUrlForm();
  }

  function createFromUrl() {
    var d = readUrlDetails();
    var checks = checkDetails(d);
    if (!checks.every(function (c) { return c.ok; })) {
      setMsg('urlSaveMsg', 'Complete all video details first.', 'err');
      return;
    }
    if (state.items.some(function (i) { return i.id === d.id; })) {
      setMsg('urlSaveMsg', 'A title with the id "' + d.id + '" already exists. Change the Id.', 'err');
      return;
    }
    var episodic = d.category === 'SERIES' || d.category === 'ANIME';
    var format = d.videoFormat === 'AUTO' ? detectFormat(d.videoUrl) : d.videoFormat;
    var btn = $('createFromUrlBtn');
    btn.disabled = true;
    setMsg('urlSaveMsg', 'Saving...', '');

    var itemPayload = {
      id: d.id,
      title: d.title,
      category: d.category,
      genres: d.genres,
      synopsis: d.synopsis,
      tagline: d.tagline,
      year: Number(d.year),
      rating: Number(d.rating),
      durationMinutes: episodic ? null : Number(d.duration),
      posterUrl: d.posterUrl,
      backdropUrl: d.backdropUrl,
      featured: d.featured,
      sortOrder: 0
    };

    var chain = api('save_item', itemPayload);
    if (episodic) {
      var epId = d.id + '-s01e01';
      chain = chain.then(function () {
        return api('save_episode', {
          id: epId,
          itemId: d.id,
          title: d.title,
          season: 1,
          number: 1,
          synopsis: d.synopsis,
          durationMinutes: Number(d.duration),
          thumbnailUrl: d.backdropUrl
        });
      }).then(function () {
        return api('save_source', {
          itemId: null,
          episodeId: epId,
          url: d.videoUrl,
          format: format,
          hostedOnServer: false,
          label: d.sourceLabel || 'Episode 1',
          sortOrder: 0
        });
      });
    } else {
      chain = chain.then(function () {
        return api('save_source', {
          itemId: d.id,
          episodeId: null,
          url: d.videoUrl,
          format: format,
          hostedOnServer: false,
          label: d.sourceLabel,
          sortOrder: 0
        });
      });
    }

    chain.then(function () {
      state.activeItemId = d.id;
      setMsg('urlSaveMsg', 'Title created and source linked.', 'ok');
      toast('Title created');
      return refreshItems().then(function () {
        if (state.r2Loaded) loadR2Objects();
        switchTab('titles');
        window.scrollTo({ top: 0, behavior: 'smooth' });
      });
    }).catch(function (e) {
      setMsg('urlSaveMsg', e.message || 'Could not create the title.', 'err');
    }).then(function () {
      updateUrlForm();
    });
  }

  // ---------- App update settings ----------
  function loadUpdateConfig() {
    setMsg('updateMsg', 'Loading...', '');
    api('get_update_config', {}).then(function (c) {
      state.updateConfig = c;
      $('uCode').value = c.latestVersionCode != null ? c.latestVersionCode : '';
      $('uName').value = c.latestVersionName || '';
      $('uUrl').value = c.updateUrl || '';
      $('uNotes').value = c.notes || '';
      $('uRequired').checked = !!c.required;
      setMsg('updateMsg', '', '');
    }).catch(function (e) { setMsg('updateMsg', e.message, 'err'); });
  }

  function bindUpdate() {
    $('saveUpdateBtn').addEventListener('click', function () {
      var code = val('uCode'), name = val('uName'), url = val('uUrl');
      if (!/^\d+$/.test(code) || Number(code) < 1) { setMsg('updateMsg', 'Version code must be a positive whole number.', 'err'); return; }
      if (!name) { setMsg('updateMsg', 'Version name is required.', 'err'); return; }
      if (!isHttpUrl(url)) { setMsg('updateMsg', 'Update URL must start with http:// or https://', 'err'); return; }
      $('saveUpdateBtn').disabled = true;
      api('save_update_config', {
        latestVersionCode: Number(code), latestVersionName: name,
        updateUrl: url, notes: val('uNotes'), required: checked('uRequired')
      }).then(function () {
        setMsg('updateMsg', 'Update settings saved.', 'ok');
        toast('Update settings saved');
      }).catch(function (e) { setMsg('updateMsg', e.message, 'err'); })
        .then(function () { $('saveUpdateBtn').disabled = false; });
    });
  }

  // ---------- Storage settings ----------
  function showCorsNeeded() {
    $('corsBtn').hidden = false;
    $('corsHelp').hidden = false;
    $('corsStatus').textContent = 'Browser uploads are blocked. The bucket CORS rule is not set. The "Allow browser uploads" button below can set it.';
    $('corsStatus').className = 'hint small';
  }

  /** Checks if the bucket CORS rule lets the browser upload files. */
  function checkR2Cors() {
    var status = $('corsStatus');
    if (!status) return;
    $('corsBtn').hidden = true;
    $('corsHelp').hidden = true;
    status.textContent = 'Checking browser upload permission...';
    status.className = 'hint small';
    uploadApi('presign', { key: 'atlas-test/cors-check.txt', provider: 'r2' }).then(function (presign) {
      return fetch(presign.uploadUrl, {
        method: 'OPTIONS',
        headers: {
          'Origin': location.origin,
          'Access-Control-Request-Method': 'PUT',
          'Access-Control-Request-Headers': 'content-type'
        }
      }).then(function (res) {
        if (res.status >= 200 && res.status < 300 && res.headers.get('access-control-allow-origin')) {
          status.textContent = 'Browser uploads are allowed. The bucket CORS rule is set.';
          status.className = 'hint small ok-text';
        } else {
          showCorsNeeded();
        }
      });
    }).catch(function () {
      // presign fails when the R2 settings are not saved yet.
      status.textContent = 'Save the R2 settings first. Then this page checks the browser upload rule.';
      status.className = 'hint small';
    });
  }

  function loadStorageConfigs() {
    setMsg('r2Msg', 'Loading...', '');
    api('get_storage_configs', {}).then(function (c) {
      var r2 = c.r2 || {};
      $('rAccount').value = r2.accountId || '';
      $('rBucket').value = r2.bucket || '';
      $('rBase').value = r2.publicBaseUrl || '';
      $('rKey').value = r2.accessKeyId || '';
      $('rSecret').value = '';
      $('rSecret').placeholder = r2.hasSecretAccessKey ? 'Saved. Leave blank to keep it.' : 'R2 API token secret';

      var b2 = c.b2 || {};
      $('b2Endpoint').value = b2.endpoint || '';
      $('b2Bucket').value = b2.bucket || '';
      $('b2Base').value = b2.publicBaseUrl || '';
      $('b2Key').value = b2.keyId || '';
      $('b2Secret').value = '';
      $('b2Secret').placeholder = b2.hasApplicationKey ? 'Saved. Leave blank to keep it.' : 'Application key';

      var cl = c.cloudinary || {};
      $('clCloud').value = cl.cloudName || '';
      $('clKey').value = cl.apiKey || '';
      $('clSecret').value = '';
      $('clSecret').placeholder = cl.hasApiSecret ? 'Saved. Leave blank to keep it.' : 'API secret';

      setMsg('r2Msg', '', '');
      setMsg('b2Msg', '', '');
      setMsg('clMsg', '', '');
      if (r2.hasSecretAccessKey) checkR2Cors();
      else {
        $('corsBtn').hidden = true;
        $('corsHelp').hidden = true;
        $('corsStatus').textContent = 'Save the R2 settings first. Then this page checks the browser upload rule.';
        $('corsStatus').className = 'hint small';
      }
    }).catch(function (e) { setMsg('r2Msg', e.message, 'err'); });
  }

  function saveStorageProvider(provider, payload, btnId, msgId, doneText) {
    var btn = $(btnId);
    btn.disabled = true;
    api('save_storage_config', Object.assign({ provider: provider }, payload)).then(function () {
      setMsg(msgId, doneText, 'ok');
      toast(doneText);
      return true;
    }).catch(function (e) {
      setMsg(msgId, e.message, 'err');
      return false;
    }).then(function (ok) { btn.disabled = false; return ok; });
  }

  function bindStorage() {
    $('saveR2Btn').addEventListener('click', function () {
      var accountId = val('rAccount'), bucket = val('rBucket'), base = val('rBase'), key = val('rKey'), secret = val('rSecret');
      if (!accountId || !bucket || !isHttpUrl(base) || !key) {
        setMsg('r2Msg', 'Account ID, bucket, public base URL and access key ID are required.', 'err');
        return;
      }
      saveStorageProvider('r2', {
        accountId: accountId, bucket: bucket, publicBaseUrl: base,
        accessKeyId: key, secretAccessKey: secret
      }, 'saveR2Btn', 'r2Msg', 'R2 settings saved.').then(function (saved) {
        if (!saved) return;
        $('rSecret').value = '';
        $('rSecret').placeholder = 'Saved. Leave blank to keep it.';
        checkR2Cors();
      });
    });
    $('saveB2Btn').addEventListener('click', function () {
      var endpoint = val('b2Endpoint').replace(/^https?:\/\//i, ''), bucket = val('b2Bucket'), base = val('b2Base'), key = val('b2Key'), secret = val('b2Secret');
      if (!endpoint || !bucket || !isHttpUrl(base) || !key) {
        setMsg('b2Msg', 'S3 endpoint, bucket, public base URL and key ID are required.', 'err');
        return;
      }
      saveStorageProvider('b2', {
        endpoint: endpoint, bucket: bucket, publicBaseUrl: base,
        keyId: key, applicationKey: secret
      }, 'saveB2Btn', 'b2Msg', 'B2 settings saved.').then(function (saved) {
        if (!saved) return;
        $('b2Secret').value = '';
        $('b2Secret').placeholder = 'Saved. Leave blank to keep it.';
      });
    });
    $('saveClBtn').addEventListener('click', function () {
      var cloudName = val('clCloud'), apiKey = val('clKey'), apiSecret = val('clSecret');
      if (!cloudName || !apiKey) {
        setMsg('clMsg', 'Cloud name and API key are required.', 'err');
        return;
      }
      saveStorageProvider('cloudinary', {
        cloudName: cloudName, apiKey: apiKey, apiSecret: apiSecret
      }, 'saveClBtn', 'clMsg', 'Cloudinary settings saved.').then(function (saved) {
        if (!saved) return;
        $('clSecret').value = '';
        $('clSecret').placeholder = 'Saved. Leave blank to keep it.';
      });
    });
    $('corsBtn').addEventListener('click', function () {
      setMsg('r2Msg', 'Setting bucket CORS...', '');
      uploadApi('setup_cors', { provider: 'r2' }).then(function () {
        setMsg('r2Msg', 'Bucket CORS is set. Browser uploads can work now.', 'ok');
        checkR2Cors();
      }).catch(function (e) {
        var msg = (e && e.message) || '';
        if (/HTTP 403|permission/i.test(msg)) {
          setMsg('r2Msg', 'The saved R2 token can upload files, but it cannot change bucket settings. Use a temporary token with Admin Read & Write for this button, then save your Object Read & Write token again. Or set the rule by hand in Cloudflare: R2 > atlas > Settings > CORS policy, allow GET, HEAD and PUT for all origins.', 'err');
        } else {
          setMsg('r2Msg', msg || 'Could not set bucket CORS.', 'err');
        }
      });
    });
  }

  // ---------- Password ----------
  function bindPassword() {
    $('changePwBtn').addEventListener('click', function () {
      var a = val('newPw'), b = val('newPw2');
      if (a.length < 8) { setMsg('pwMsg', 'Password must be at least 8 characters.', 'err'); return; }
      if (a !== b) { setMsg('pwMsg', 'The two passwords do not match.', 'err'); return; }
      $('changePwBtn').disabled = true;
      api('change_password', { newPassword: a }).then(function () {
        adminPassword = a;
        sessionStorage.setItem('atlas_admin_pw', a);
        $('newPw').value = '';
        $('newPw2').value = '';
        setMsg('pwMsg', 'Password changed.', 'ok');
        toast('Password changed');
      }).catch(function (e) { setMsg('pwMsg', e.message, 'err'); })
        .then(function () { $('changePwBtn').disabled = false; });
    });
  }

  // ---------- Bulk upload (ported from the web edge function) ----------
  var VIDEO_EXT = /\.(mp4|m4v|mov|webm|mkv|m3u8|ts|mpd|m4s)$/i;
  var IMAGE_EXT = /\.(jpg|jpeg|png|webp|gif)$/i;

  function bulkLog(msg) {
    var el = $('bulkLog');
    var div = document.createElement('div');
    div.textContent = msg;
    el.appendChild(div);
    el.scrollTop = el.scrollHeight;
  }
  function pct(l, t) { return t ? Math.round(l / t * 100) + '%' : ''; }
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
  function bulkNewGroup(title, key) {
    return { key: key, title: title, category: 'MOVIE', genres: '', synopsis: '', year: '', rating: '', poster: null, backdrop: null, videos: [], episodes: [] };
  }
  function addFileToGroup(g, file, name) {
    if (VIDEO_EXT.test(name)) {
      var ep = parseEpisode(name);
      if (ep) g.episodes.push({ season: ep.season, number: ep.number, title: pretty(name), file: file, name: name });
      else g.videos.push(file);
    } else if (IMAGE_EXT.test(name)) {
      var base = stripExt(name).toLowerCase();
      if (base.indexOf('backdrop') >= 0 || base.indexOf('fanart') >= 0) { if (!g.backdrop) g.backdrop = file; }
      else if (base.indexOf('poster') >= 0 || base.indexOf('cover') >= 0 || base.indexOf('folder') >= 0) { if (!g.poster) g.poster = file; }
      else if (!g.poster) { g.poster = file; }
      else if (!g.backdrop) { g.backdrop = file; }
    }
  }

  function scanBulkFiles(fileList) {
    var groups = [];
    state.bulkExisting = null;
    $('bulkLog').innerHTML = '';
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
        if (!byKey[key]) byKey[key] = bulkNewGroup(pretty(key), key);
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
          var g = bulkNewGroup(pretty(name), key);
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
          if (base === lk + '-poster' || base === lk + '_poster' || base === lk + '.poster' || base === 'poster') { g.poster = img; matched = true; break; }
          if (base === lk + '-backdrop' || base === lk + '_backdrop' || base === lk + '.backdrop' || base === 'backdrop') { g.backdrop = img; matched = true; break; }
        }
        if (!matched && groups.length === 1) {
          var single = groups[0];
          if (base.indexOf('poster') >= 0 || base.indexOf('cover') >= 0) single.poster = img;
          else if (base.indexOf('backdrop') >= 0 || base.indexOf('fanart') >= 0) single.backdrop = img;
        }
      });
    }

    var infoFiles = files.filter(function (f) { return /(^|\/)info\.json$/i.test(f.webkitRelativePath || f.name); });
    Promise.all(infoFiles.map(function (f) {
      var rel = f.webkitRelativePath || f.name;
      var parts = rel.split('/').filter(Boolean);
      var key = parts.length >= 3 ? parts[1] : stripExt(parts[parts.length - 1]);
      var g = groups.filter(function (x) { return x.key === key; })[0];
      if (!g) return Promise.resolve();
      return f.text().then(function (txt) {
        var obj = JSON.parse(txt);
        if (obj.title) g.title = String(obj.title);
        if (obj.category && /^(ANIME|MOVIE|SERIES|VIDEO)$/i.test(obj.category)) g.category = obj.category.toUpperCase();
        if (Array.isArray(obj.genres)) g.genres = obj.genres.join(', ');
        else if (typeof obj.genres === 'string') g.genres = obj.genres;
        if (obj.synopsis) g.synopsis = String(obj.synopsis);
        if (obj.year != null) g.year = String(obj.year);
        if (obj.rating != null) g.rating = String(obj.rating);
      }).catch(function () {});
    })).then(function () {
      groups.forEach(function (g) {
        if (g.episodes.length > 0 && g.category === 'MOVIE') g.category = 'SERIES';
        g.episodes.sort(function (a, b) { return a.season - b.season || a.number - b.number; });
      });
      state.bulkGroups = groups;
      renderBulkGroups();
      setMsg('bulkScanMsg', groups.length
        ? ('Found ' + groups.length + ' title' + (groups.length > 1 ? 's' : '') + '. Check the details, then upload.')
        : 'No video files found. Pick a folder with one subfolder per title, or pick video files.', groups.length ? '' : 'err');
    });
  }

  function renderBulkGroups() {
    var host = $('bulkGroups');
    host.innerHTML = '';
    $('bulkUploadRow').hidden = !state.bulkGroups.length;
    state.bulkGroups.forEach(function (g) {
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
        '<div class="grid2">' +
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
        '<div class="file-row">' +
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
  }

  function ensureExistingBulk() {
    if (state.bulkExisting) return Promise.resolve(state.bulkExisting);
    return api('list_items', {}).then(function (data) {
      state.bulkExisting = {};
      (data.items || []).forEach(function (i) { state.bulkExisting[i.id] = i; });
      return state.bulkExisting;
    });
  }
  function bulkSourceUrls(item) {
    var urls = {};
    (item.sources || []).forEach(function (s) { urls[s.url] = true; });
    (item.episodes || []).forEach(function (e) { (e.sources || []).forEach(function (s) { urls[s.url] = true; }); });
    return urls;
  }
  function putFile(url, file, onProgress, extraFields) {
    return new Promise(function (resolve, reject) {
      var xhr = new XMLHttpRequest();
      xhr.open('POST', url);
      xhr.upload.onprogress = function (e) {
        if (e.lengthComputable && onProgress) onProgress(e.loaded, e.total);
      };
      xhr.onload = function () {
        if (xhr.status >= 200 && xhr.status < 300) resolve();
        else reject(new Error('Upload failed (HTTP ' + xhr.status + ')'));
      };
      xhr.onerror = function () { reject(new Error('Upload failed. Check the storage CORS setting.')); };
      var form = new FormData();
      Object.keys(extraFields || {}).forEach(function (k) { form.append(k, extraFields[k]); });
      form.append('file', file);
      xhr.send(form);
    });
  }
  function uploadOne(file, key, onProgress) {
    return uploadApi('presign', { key: key }).then(function (presign) {
      if (presign.method === 'POST') {
        return putFile(presign.uploadUrl, file, onProgress, presign.fields).then(function () { return presign.publicUrl; });
      }
      return putFile(presign.uploadUrl, file, onProgress).then(function () { return presign.publicUrl; });
    });
  }

  function bulkUploadAll() {
    if (state.bulkUploading) return;
    state.bulkUploading = true;
    $('bulkUploadBtn').disabled = true;
    setMsg('bulkMsg', 'Uploading...', '');
    var okCount = 0;
    var errors = [];
    var groups = state.bulkGroups;

    ensureExistingBulk().then(function (existing) {
      var usedIds = {};
      var chain = Promise.resolve();
      groups.forEach(function (g, gi) {
        chain = chain.then(function () {
          var baseId = slugify(g.title);
          var itemId = baseId;
          var n = 2;
          while (usedIds[itemId]) { itemId = baseId + '-' + n; n++; }
          usedIds[itemId] = true;
          var category = (g.category || 'MOVIE').toUpperCase();
          var episodic = category === 'SERIES' || category === 'ANIME';
          var prev = existing[itemId] || null;
          var knownUrls = prev ? bulkSourceUrls(prev) : {};
          var posterUrl = prev ? (prev.posterUrl || '') : '';
          var backdropUrl = prev ? (prev.backdropUrl || '') : '';
          setMsg('bulkMsg', 'Title ' + (gi + 1) + ' of ' + groups.length + ': ' + g.title, '');

          var step = Promise.resolve();
          if (g.poster) {
            step = step.then(function () {
              bulkLog('Uploading poster for ' + g.title + '...');
              return uploadOne(g.poster, itemId + '/poster' + extOf(g.poster.name), function (l, t) {
                setMsg('bulkMsg', 'Poster ' + pct(l, t), '');
              });
            }).then(function (u) { posterUrl = u; });
          }
          if (g.backdrop) {
            step = step.then(function () {
              bulkLog('Uploading backdrop for ' + g.title + '...');
              return uploadOne(g.backdrop, itemId + '/backdrop' + extOf(g.backdrop.name), function (l, t) {
                setMsg('bulkMsg', 'Backdrop ' + pct(l, t), '');
              });
            }).then(function (u) { backdropUrl = u; });
          }
          step = step.then(function () {
            return api('save_item', {
              id: itemId, title: g.title, category: category,
              genres: String(g.genres || '').split(',').map(function (x) { return x.trim(); }).filter(Boolean),
              synopsis: g.synopsis || '', tagline: null,
              year: g.year ? parseInt(g.year, 10) : null,
              rating: g.rating ? parseFloat(g.rating) : null,
              durationMinutes: null,
              posterUrl: posterUrl || null,
              backdropUrl: backdropUrl || null,
              featured: false, sortOrder: 0
            });
          }).then(function () { bulkLog('Saved title ' + g.title + ' (' + itemId + ').'); });

          if (episodic) {
            var eps = g.episodes.slice();
            if (!eps.length && g.videos.length) {
              g.videos.forEach(function (f, i) {
                eps.push({ season: 1, number: i + 1, title: pretty(f.name), file: f, name: f.name });
              });
            }
            eps.forEach(function (ep) {
              var epId = itemId + '-s' + pad2(ep.season) + 'e' + pad2(ep.number);
              step = step.then(function () {
                setMsg('bulkMsg', g.title + ': upload S' + pad2(ep.season) + 'E' + pad2(ep.number), '');
                return uploadOne(ep.file, itemId + '/' + epId + extOf(ep.name), function (l, t) {
                  setMsg('bulkMsg', g.title + ': ' + ep.name + ' ' + pct(l, t), '');
                });
              }).then(function (epUrl) {
                bulkLog('Uploaded ' + ep.name + '.');
                return api('save_episode', {
                  id: epId, itemId: itemId, title: ep.title || ('Episode ' + ep.number),
                  season: ep.season, number: ep.number, synopsis: '',
                  durationMinutes: null, thumbnailUrl: null
                }).then(function () {
                  if (knownUrls[epUrl]) return null;
                  return api('save_source', {
                    itemId: null, episodeId: epId, url: epUrl,
                    format: guessFormat(ep.name), hostedOnServer: false,
                    label: 'Episode ' + ep.number, sortOrder: 0
                  }).then(function () {
                    knownUrls[epUrl] = true;
                    bulkLog('Linked source for S' + pad2(ep.season) + 'E' + pad2(ep.number) + '.');
                  });
                });
              });
            });
          } else {
            g.videos.forEach(function (vf, vi) {
              step = step.then(function () {
                setMsg('bulkMsg', g.title + ': upload ' + vf.name, '');
                return uploadOne(vf, itemId + '/' + safeName(vf.name), function (l, t) {
                  setMsg('bulkMsg', g.title + ': ' + vf.name + ' ' + pct(l, t), '');
                });
              }).then(function (vUrl) {
                bulkLog('Uploaded ' + vf.name + '.');
                if (knownUrls[vUrl]) return null;
                return api('save_source', {
                  itemId: itemId, episodeId: null, url: vUrl,
                  format: guessFormat(vf.name), hostedOnServer: false,
                  label: null, sortOrder: vi
                }).then(function () {
                  knownUrls[vUrl] = true;
                  bulkLog('Linked source for ' + g.title + '.');
                });
              });
            });
          }

          return step.then(function () { okCount++; }).catch(function (e) {
            errors.push(g.title + ': ' + e.message);
            bulkLog('ERROR ' + g.title + ': ' + e.message);
          });
        });
      });
      return chain;
    }).then(function () {
      state.bulkExisting = null;
      setMsg('bulkMsg', 'Finished. ' + okCount + ' title(s) created or updated.' + (errors.length ? ' ' + errors.length + ' failed.' : ''), errors.length ? 'err' : 'ok');
      refreshItems();
    }).catch(function (e) {
      setMsg('bulkMsg', e.message, 'err');
    }).then(function () {
      state.bulkUploading = false;
      $('bulkUploadBtn').disabled = false;
    });
  }

  function bindBulk() {
    $('bulkFolderInput').addEventListener('change', function (e) { scanBulkFiles(e.target.files); });
    $('bulkFilesInput').addEventListener('change', function (e) { scanBulkFiles(e.target.files); });
    $('bulkUploadBtn').addEventListener('click', bulkUploadAll);
  }

  // ---------- Init ----------
  function init() {
    if (supabaseUrl) $('supabaseUrlInput').value = supabaseUrl;
    $('loginBtn').addEventListener('click', unlock);
    $('pw').addEventListener('keydown', function (e) { if (e.key === 'Enter') unlock(); });
    $('lockBtn').addEventListener('click', lock);
    $('addTitleBtn').addEventListener('click', function () { openItemEditor(null); });
    $('reloadBtn').addEventListener('click', function () { refreshItems().then(function () { toast('Catalog reloaded'); }); });
    $('searchTitles').addEventListener('input', renderTitleList);
    document.querySelectorAll('.tab').forEach(function (b) {
      b.addEventListener('click', function () { switchTab(b.getAttribute('data-tab')); });
    });
    $('modalRoot').addEventListener('click', function (e) {
      if (e.target === $('modalRoot')) closeModal();
    });
    document.addEventListener('keydown', function (e) { if (e.key === 'Escape' && !$('modalRoot').hidden) closeModal(); });

    bindPlayer();
    bindUrlForm();
    bindBulk();
    bindUpdate();
    bindStorage();
    bindPassword();

    if (adminPassword) {
      $('pw').value = adminPassword;
      api('verify_password', {}).then(function () {
        showApp();
      }).catch(function () {
        adminPassword = '';
        sessionStorage.removeItem('atlas_admin_pw');
        $('pw').value = '';
      });
    }
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init);
  else init();
})();
