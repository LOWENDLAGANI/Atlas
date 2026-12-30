// Atlas admin catalog API.
//
// Unlocks with the admin password (stored as a bcrypt hash in public.admin_config).
// The password travels in the `x-admin-password` header. Every request is checked
// against public.admin_check_password() before any catalog read or write.
//
// POST /functions/v1/admin
//   headers: x-admin-password: <admin password>
//   body:    { "action": "...", "payload": { ... } }
//
// Actions:
//   verify_password  -> true
//   change_password  -> { newPassword }                 (min 8 characters)
//   list_items       -> { items: [...] }                (nested episodes + sources, with ids)
//   save_item        -> item fields                     (insert or update by id)
//   delete_item      -> { id }
//   save_episode     -> episode fields                  (insert or update by id)
//   delete_episode   -> { id }
//   save_source      -> source fields                   (insert when id is 0/missing, else update)
//   delete_source    -> { id }
//   get_update_config  -> { latestVersionCode, latestVersionName, updateUrl, notes, required }
//   save_update_config -> same fields                     (required: force update before app use)
//   get_r2_config      -> R2 settings without the secret key
//   save_r2_config     -> { accountId, bucket, publicBaseUrl, accessKeyId, secretAccessKey }
//
// Deploy: supabase functions deploy admin --no-verify-jwt

import { createClient } from 'jsr:@supabase/supabase-js@2';

const CORS_HEADERS: Record<string, string> = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type, x-admin-password',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
};

const CATEGORIES = ['ANIME', 'MOVIE', 'SERIES', 'VIDEO'];
const FORMATS = ['AUTO', 'MP4', 'HLS', 'DASH'];

// deno-lint-ignore no-explicit-any
type Row = Record<string, any>;

function respond(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      'Content-Type': 'application/json; charset=utf-8',
      'Cache-Control': 'no-store',
      ...CORS_HEADERS,
    },
  });
}

const ok = (data: unknown = null) => respond({ ok: true, data });
const fail = (error: string, status = 400) => respond({ ok: false, error }, status);
const sleep = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

function text(value: unknown): string {
  return typeof value === 'string' ? value.trim() : '';
}

function nullableText(value: unknown): string | null {
  const value2 = text(value);
  return value2.length > 0 ? value2 : null;
}

function nullableInt(value: unknown): number | null {
  if (value === null || value === undefined || value === '') return null;
  const parsed = Number(value);
  return Number.isFinite(parsed) ? Math.trunc(parsed) : null;
}

function intOr(value: unknown, fallback: number): number {
  const parsed = nullableInt(value);
  return parsed === null ? fallback : parsed;
}

function nullableNumber(value: unknown): number | null {
  if (value === null || value === undefined || value === '') return null;
  const parsed = Number(value);
  return Number.isFinite(parsed) ? parsed : null;
}

function genresOf(value: unknown): string[] {
  if (!Array.isArray(value)) return [];
  return value.map((genre) => text(genre)).filter((genre) => genre.length > 0);
}

function sourceRow(source: Row) {
  return {
    id: Number(source.id),
    itemId: source.item_id ?? null,
    episodeId: source.episode_id ?? null,
    url: source.url,
    format: source.format,
    hostedOnServer: source.hosted_on_server === true,
    label: source.label ?? null,
    sortOrder: Number(source.sort_order ?? 0),
  };
}

Deno.serve(async (req: Request): Promise<Response> => {
  if (req.method === 'OPTIONS') {
    return new Response(null, { status: 204, headers: CORS_HEADERS });
  }
  if (req.method !== 'POST') {
    return fail('Method not allowed', 405);
  }

  const supabaseUrl = Deno.env.get('SUPABASE_URL');
  const serviceKey = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY');
  if (!supabaseUrl || !serviceKey) {
    console.error('admin: SUPABASE_URL / SUPABASE_SERVICE_ROLE_KEY are not set');
    return fail('Server is not configured', 500);
  }

  let body: Row;
  try {
    body = await req.json();
  } catch {
    return fail('Invalid JSON body', 400);
  }

  const action = text(body.action);
  const payload: Row = (body.payload && typeof body.payload === 'object') ? body.payload as Row : {};
  const password = req.headers.get('x-admin-password') ?? '';

  const supabase = createClient(supabaseUrl, serviceKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  // Password gate for every action, including verify_password.
  const { data: valid, error: verifyError } = await supabase.rpc('admin_check_password', {
    p_password: password,
  });
  if (verifyError) {
    console.error('admin: password check failed', verifyError);
    return fail('Server error', 500);
  }
  if (valid !== true) {
    await sleep(600);
    return fail('Wrong password', 401);
  }

  try {
    switch (action) {
      case 'verify_password':
        return ok(true);

      case 'change_password': {
        const newPassword = text(payload.newPassword);
        if (newPassword.length < 8) {
          return fail('Password must be at least 8 characters');
        }
        const { error } = await supabase.rpc('admin_set_password', { p_new_password: newPassword });
        if (error) {
          console.error('admin: set password failed', error);
          return fail(error.message || 'Could not change password', 500);
        }
        return ok(true);
      }

      case 'list_items': {
        const [itemsRes, episodesRes, sourcesRes] = await Promise.all([
          supabase.from('items').select('*').order('featured', { ascending: false }).order('sort_order').order('title'),
          supabase.from('episodes').select('*').order('season').order('number'),
          supabase.from('sources').select('*').order('sort_order').order('id'),
        ]);
        const listError = itemsRes.error || episodesRes.error || sourcesRes.error;
        if (listError) {
          console.error('admin: list failed', listError);
          return fail('Could not load catalog', 500);
        }

        const and = sourcesRes.data as Row[];
        const sourcesByEpisode = new Map<string, Row[]>();
        const sourcesByItem = new Map<string, Row[]>();
        for (const s of and) {
          const mapped = sourceRow(s);
          if (mapped.episodeId) {
            const list = sourcesByEpisode.get(mapped.episodeId) ?? [];
            list.push(mapped);
            sourcesByEpisode.set(mapped.episodeId, list);
          } else if (mapped.itemId) {
            const list = sourcesByItem.get(mapped.itemId) ?? [];
            list.push(mapped);
            sourcesByItem.set(mapped.itemId, list);
          }
        }

        const episodesByItem = new Map<string, Row[]>();
        for (const e of episodesRes.data as Row[]) {
          const mapped = {
            id: e.id,
            itemId: e.item_id,
            title: e.title,
            season: Number(e.season),
            number: Number(e.number),
            synopsis: e.synopsis ?? '',
            durationMinutes: e.duration_minutes ?? null,
            thumbnailUrl: e.thumbnail_url ?? null,
            sources: sourcesByEpisode.get(e.id) ?? [],
          };
          const list = episodesByItem.get(e.item_id) ?? [];
          list.push(mapped);
          episodesByItem.set(e.item_id, list);
        }

        const items = (itemsRes.data as Row[]).map((i) => ({
          id: i.id,
          title: i.title,
          category: i.category,
          genres: Array.isArray(i.genres) ? i.genres : [],
          synopsis: i.synopsis ?? '',
          tagline: i.tagline ?? null,
          year: i.year ?? null,
          rating: i.rating === null || i.rating === undefined ? null : Number(i.rating),
          durationMinutes: i.duration_minutes ?? null,
          posterUrl: i.poster_url ?? null,
          backdropUrl: i.backdrop_url ?? null,
          featured: i.featured === true,
          sortOrder: Number(i.sort_order ?? 0),
          sources: sourcesByItem.get(i.id) ?? [],
          episodes: episodesByItem.get(i.id) ?? [],
        }));

        return ok({ items });
      }

      case 'save_item': {
        const id = text(payload.id);
        const title = text(payload.title);
        const category = text(payload.category).toUpperCase();
        if (!id) return fail('Item id is required');
        if (!title) return fail('Title is required');
        if (!CATEGORIES.includes(category)) return fail('Category must be ANIME, MOVIE, SERIES or VIDEO');

        const row = {
          id,
          title,
          category,
          genres: genresOf(payload.genres),
          synopsis: text(payload.synopsis),
          tagline: nullableText(payload.tagline),
          year: nullableInt(payload.year),
          rating: nullableNumber(payload.rating),
          duration_minutes: nullableInt(payload.durationMinutes),
          poster_url: nullableText(payload.posterUrl),
          backdrop_url: nullableText(payload.backdropUrl),
          featured: payload.featured === true,
          sort_order: intOr(payload.sortOrder, 0),
        };
        const { error } = await supabase.from('items').upsert(row, { onConflict: 'id' });
        if (error) {
          console.error('admin: save_item failed', error);
          return fail(error.message || 'Could not save item');
        }
        return ok(row);
      }

      case 'delete_item': {
        const id = text(payload.id);
        if (!id) return fail('Item id is required');
        const { error } = await supabase.from('items').delete().eq('id', id);
        if (error) {
          console.error('admin: delete_item failed', error);
          return fail(error.message || 'Could not delete item', 500);
        }
        return ok(true);
      }

      case 'save_episode': {
        const id = text(payload.id);
        const itemId = text(payload.itemId);
        const title = text(payload.title);
        if (!id) return fail('Episode id is required');
        if (!itemId) return fail('Item id is required');
        if (!title) return fail('Episode title is required');

        const row = {
          id,
          item_id: itemId,
          title,
          season: intOr(payload.season, 1),
          number: intOr(payload.number, 1),
          synopsis: text(payload.synopsis),
          duration_minutes: nullableInt(payload.durationMinutes),
          thumbnail_url: nullableText(payload.thumbnailUrl),
        };
        const { error } = await supabase.from('episodes').upsert(row, { onConflict: 'id' });
        if (error) {
          console.error('admin: save_episode failed', error);
          return fail(error.message || 'Could not save episode');
        }
        return ok(row);
      }

      case 'delete_episode': {
        const id = text(payload.id);
        if (!id) return fail('Episode id is required');
        const { error } = await supabase.from('episodes').delete().eq('id', id);
        if (error) {
          console.error('admin: delete_episode failed', error);
          return fail(error.message || 'Could not delete episode', 500);
        }
        return ok(true);
      }

      case 'save_source': {
        const itemId = nullableText(payload.itemId);
        const episodeId = nullableText(payload.episodeId);
        const url = text(payload.url);
        const format = text(payload.format).toUpperCase() || 'AUTO';
        if (!itemId && !episodeId) return fail('Source needs an item or an episode');
        if (itemId && episodeId) return fail('Source belongs to either an item or an episode, not both');
        if (!url) return fail('Source URL is required');
        if (!/^https?:\/\//i.test(url)) return fail('Source URL must start with http:// or https://');
        if (!FORMATS.includes(format)) return fail('Format must be AUTO, MP4, HLS or DASH');

        const row = {
          item_id: episodeId ? null : itemId,
          episode_id: episodeId,
          url,
          format,
          hosted_on_server: payload.hostedOnServer === true,
          label: nullableText(payload.label),
          sort_order: intOr(payload.sortOrder, 0),
        };
        const existingId = nullableInt(payload.id);
        const result = existingId && existingId > 0
          ? await supabase.from('sources').update(row).eq('id', existingId)
          : await supabase.from('sources').insert(row);
        if (result.error) {
          console.error('admin: save_source failed', result.error);
          return fail(result.error.message || 'Could not save source');
        }
        return ok(true);
      }

      case 'delete_source': {
        const id = nullableInt(payload.id);
        if (!id || id <= 0) return fail('Source id is required');
        const { error } = await supabase.from('sources').delete().eq('id', id);
        if (error) {
          console.error('admin: delete_source failed', error);
          return fail(error.message || 'Could not delete source', 500);
        }
        return ok(true);
      }

      case 'get_update_config': {
        const { data, error } = await supabase
          .from('app_config')
          .select('*')
          .eq('id', 1)
          .maybeSingle();
        if (error) {
          console.error('admin: get_update_config failed', error);
          return fail('Could not load update config', 500);
        }
        const row = (data ?? {}) as Row;
        return ok({
          latestVersionCode: Number(row.latest_version_code ?? 1),
          latestVersionName: row.latest_version_name ?? '1.0.0',
          updateUrl: row.update_url ?? '',
          notes: row.notes ?? '',
          required: row.required === true,
        });
      }

      case 'save_update_config': {
        const latestVersionCode = nullableInt(payload.latestVersionCode);
        const latestVersionName = text(payload.latestVersionName);
        const updateUrl = text(payload.updateUrl);
        if (!latestVersionCode || latestVersionCode <= 0) {
          return fail('Latest version code must be a positive whole number');
        }
        if (!latestVersionName) return fail('Latest version name is required');
        if (!updateUrl) return fail('Update URL is required');
        if (!/^https?:\/\//i.test(updateUrl)) {
          return fail('Update URL must start with http:// or https://');
        }
        const row = {
          id: 1,
          latest_version_code: latestVersionCode,
          latest_version_name: latestVersionName,
          update_url: updateUrl,
          notes: text(payload.notes),
          required: payload.required === true,
          updated_at: new Date().toISOString(),
        };
        const { error } = await supabase.from('app_config').upsert(row, { onConflict: 'id' });
        if (error) {
          console.error('admin: save_update_config failed', error);
          return fail(error.message || 'Could not save update config');
        }
        return ok({
          latestVersionCode,
          latestVersionName,
          updateUrl,
          notes: row.notes,
          required: row.required,
        });
      }

      case 'get_r2_config': {
        const { data, error } = await supabase
          .from('r2_config')
          .select('*')
          .eq('id', 1)
          .maybeSingle();
        if (error) {
          console.error('admin: get_r2_config failed', error);
          return fail('Could not load R2 settings', 500);
        }
        const row = (data ?? {}) as Row;
        return ok({
          accountId: row.account_id ?? '',
          bucket: row.bucket ?? '',
          publicBaseUrl: row.public_base_url ?? '',
          accessKeyId: row.access_key_id ?? '',
          hasSecretAccessKey: text(row.secret_access_key).length > 0,
        });
      }

      case 'save_r2_config': {
        const accountId = text(payload.accountId);
        const bucket = text(payload.bucket);
        const publicBaseUrl = text(payload.publicBaseUrl).replace(/\/+$/, '');
        const accessKeyId = text(payload.accessKeyId);
        const secretAccessKey = text(payload.secretAccessKey);
        if (!accountId) return fail('R2 account ID is required');
        if (!bucket) return fail('R2 bucket name is required');
        if (!/^https?:\/\//i.test(publicBaseUrl)) {
          return fail('Public base URL must start with https://');
        }
        if (!accessKeyId) return fail('R2 access key ID is required');
        const existing = await supabase
          .from('r2_config')
          .select('secret_access_key')
          .eq('id', 1)
          .maybeSingle();
        if (existing.error) {
          console.error('admin: read r2_config failed', existing.error);
          return fail('Could not save R2 settings', 500);
        }
        const finalSecret = secretAccessKey || (existing.data?.secret_access_key ?? '');
        if (!finalSecret) return fail('R2 secret access key is required');
        const row = {
          id: 1,
          account_id: accountId,
          bucket,
          public_base_url: publicBaseUrl,
          access_key_id: accessKeyId,
          secret_access_key: finalSecret,
          updated_at: new Date().toISOString(),
        };
        const { error } = await supabase.from('r2_config').upsert(row, { onConflict: 'id' });
        if (error) {
          console.error('admin: save_r2_config failed', error);
          return fail(error.message || 'Could not save R2 settings');
        }
        return ok({ accountId, bucket, publicBaseUrl, accessKeyId, hasSecretAccessKey: true });
      }

      default:
        return fail(`Unknown action: ${action || '(empty)'}`, 400);
    }
  } catch (error) {
    console.error('admin: unexpected error', error);
    return fail('Server error', 500);
  }
});
