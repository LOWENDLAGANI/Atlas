// Atlas storage upload helper.
//
// The admin panel and the web bulk uploader use this function to get a
// short-lived signed upload for Cloudflare R2, Backblaze B2 (both over the
// S3-compatible API) or Cloudinary, then upload the file directly from the
// browser. Storage credentials never leave Supabase.
//
// POST /functions/v1/upload
//   headers: x-admin-password: <admin password>
//   body:    { "action": "...", "payload": { ... } }
//
// Actions:
//   presign      -> { key, provider? }   returns { provider, key, uploadUrl, publicUrl, method?, fields? }
//   setup_cors   -> { provider? }        sets bucket CORS for browser uploads (S3 providers)
//   list_objects -> { prefix?, provider? } returns { objects: [{ key, publicUrl, size, lastModified, provider }], errors }
//
// list_objects merges the files of every configured provider into one list.
//
// Deploy: supabase functions deploy upload --no-verify-jwt

import { createClient } from 'jsr:@supabase/supabase-js@2';
import { AwsClient } from 'npm:aws4fetch@1.0.20';

const CORS_HEADERS: Record<string, string> = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type, x-admin-password',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
};

// deno-lint-ignore no-explicit-any
type Row = Record<string, any>;

type Provider = 'r2' | 'b2' | 'cloudinary';
const PROVIDER_ORDER: Provider[] = ['r2', 'b2', 'cloudinary'];

interface S3Config {
  provider: 'r2' | 'b2';
  accountId: string;
  bucket: string;
  publicBase: string;
  accessKeyId: string;
  secretAccessKey: string;
}

interface CloudinaryConfig {
  cloudName: string;
  apiKey: string;
  apiSecret: string;
}

interface StorageObject {
  key: string;
  publicUrl: string;
  size: number;
  lastModified: string;
  provider: Provider;
}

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

function xmlTag(block: string, name: string): string {
  const match = block.match(new RegExp(`<${name}>([\\s\\S]*?)<\\/${name}>`));
  if (!match) return '';
  return match[1]
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&apos;/g, "'")
    .replace(/&amp;/g, '&');
}

function safeKey(raw: string): string {
  const key = raw.replace(/^\/+/, '');
  if (!key || key.length > 500) throw new Error('Invalid file key');
  const parts = key.split('/');
  for (const part of parts) {
    if (!part || part === '.' || part === '..') throw new Error('Invalid file key');
  }
  return parts.map(encodeURIComponent).join('/');
}

function encodeKey(raw: string): string {
  return raw.replace(/^\/+/, '').split('/').filter(Boolean).map(encodeURIComponent).join('/');
}

function b2Region(endpoint: string): string {
  const match = endpoint.match(/s3\.([a-z0-9-]+)\.backblazeb2\.com/i);
  return match ? match[1] : 'us-west-004';
}

function cloudinaryResourceType(key: string): 'video' | 'image' | 'raw' {
  const lower = key.toLowerCase();
  if (/\.(mp4|m4v|mov|webm|mkv|m3u8|ts|mpd|m4s)$/.test(lower)) return 'video';
  if (/\.(jpg|jpeg|png|webp|gif|avif|svg)$/.test(lower)) return 'image';
  return 'raw';
}

async function sha1Hex(input: string): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-1', new TextEncoder().encode(input));
  return Array.from(new Uint8Array(digest)).map((b) => b.toString(16).padStart(2, '0')).join('');
}

function buildS3Client(cfg: S3Config): AwsClient {
  return new AwsClient({
    accessKeyId: cfg.accessKeyId,
    secretAccessKey: cfg.secretAccessKey,
    service: 's3',
    region: cfg.provider === 'b2' ? b2Region(cfg.accountId) : 'auto',
  });
}

function s3BaseUrl(cfg: S3Config): string {
  return cfg.provider === 'b2'
    ? `https://${cfg.accountId}/${encodeURIComponent(cfg.bucket)}`
    : `https://${cfg.accountId}.r2.cloudflarestorage.com/${encodeURIComponent(cfg.bucket)}`;
}

async function listS3(cfg: S3Config, client: AwsClient, prefix: string): Promise<StorageObject[]> {
  const objects: StorageObject[] = [];
  let continuationToken = '';
  let pages = 0;
  while (pages < 10) {
    pages++;
    const listUrl = new URL(s3BaseUrl(cfg));
    listUrl.searchParams.set('list-type', '2');
    listUrl.searchParams.set('max-keys', '1000');
    if (prefix) listUrl.searchParams.set('prefix', prefix);
    if (continuationToken) listUrl.searchParams.set('continuation-token', continuationToken);
    const res = await client.fetch(listUrl.toString(), { method: 'GET' });
    if (!res.ok) {
      const message = await res.text().catch(() => '');
      console.error(`upload: list_objects ${cfg.provider} failed`, res.status, message.slice(0, 400));
      throw new Error(`Could not list the ${cfg.provider === 'r2' ? 'R2' : 'B2'} bucket (HTTP ${res.status}). Check the storage permissions.`);
    }
    const xml = await res.text();
    const blocks = xml.match(/<Contents>[\s\S]*?<\/Contents>/g) ?? [];
    for (const block of blocks) {
      const key = xmlTag(block, 'Key');
      if (!key || key.endsWith('/')) continue;
      objects.push({
        key,
        publicUrl: `${cfg.publicBase}/${encodeKey(key)}`,
        size: Number(xmlTag(block, 'Size') || 0),
        lastModified: xmlTag(block, 'LastModified'),
        provider: cfg.provider,
      });
    }
    if (!/<IsTruncated>true<\/IsTruncated>/i.test(xml)) break;
    continuationToken = xmlTag(xml, 'NextContinuationToken');
    if (!continuationToken) break;
  }
  return objects;
}

async function listCloudinary(cfg: CloudinaryConfig, prefix: string): Promise<StorageObject[]> {
  const objects: StorageObject[] = [];
  const auth = btoa(`${cfg.apiKey}:${cfg.apiSecret}`);
  for (const type of ['video', 'image']) {
    let cursor = '';
    let pages = 0;
    while (pages < 5) {
      pages++;
      const url = new URL(`https://api.cloudinary.com/v1_1/${encodeURIComponent(cfg.cloudName)}/resources/${type}`);
      url.searchParams.set('max_results', '500');
      url.searchParams.set('type', 'upload');
      if (cursor) url.searchParams.set('next_cursor', cursor);
      const res = await fetch(url.toString(), {
        headers: { Authorization: `Basic ${auth}` },
      });
      if (!res.ok) {
        const message = await res.text().catch(() => '');
        console.error('upload: list_objects cloudinary failed', res.status, message.slice(0, 400));
        throw new Error(`Could not list Cloudinary files (HTTP ${res.status}). Check the Cloudinary API key.`);
      }
      const data = await res.json() as Row;
      const resources = Array.isArray(data.resources) ? data.resources as Row[] : [];
      for (const r of resources) {
        const publicId = text(r.public_id);
        if (!publicId) continue;
        const format = text(r.format);
        const key = format ? `${publicId}.${format}` : publicId;
        if (prefix && !key.startsWith(prefix)) continue;
        objects.push({
          key,
          publicUrl: text(r.secure_url) || `https://res.cloudinary.com/${cfg.cloudName}/${type}/upload/${encodeKey(key)}`,
          size: Number(r.bytes || 0),
          lastModified: text(r.created_at),
          provider: 'cloudinary',
        });
      }
      cursor = text(data.next_cursor);
      if (!cursor) break;
    }
  }
  return objects;
}

function s3CorsXml(): string {
  return [
    '<CORSConfiguration>',
    '<CORSRule>',
    '<AllowedOrigin>*</AllowedOrigin>',
    '<AllowedMethod>GET</AllowedMethod>',
    '<AllowedMethod>HEAD</AllowedMethod>',
    '<AllowedMethod>PUT</AllowedMethod>',
    '<AllowedHeader>*</AllowedHeader>',
    '<ExposeHeader>ETag</ExposeHeader>',
    '<MaxAgeSeconds>3600</MaxAgeSeconds>',
    '</CORSRule>',
    '</CORSConfiguration>',
  ].join('');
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
    console.error('upload: SUPABASE_URL / SUPABASE_SERVICE_ROLE_KEY are not set');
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

  const { data: valid, error: verifyError } = await supabase.rpc('admin_check_password', {
    p_password: password,
  });
  if (verifyError) {
    console.error('upload: password check failed', verifyError);
    return fail('Server error', 500);
  }
  if (valid !== true) {
    await sleep(600);
    return fail('Wrong password', 401);
  }

  try {
    // ---------- Load storage settings ----------
    const { data: rows, error: configError } = await supabase.from('storage_config').select('*');
    if (configError) {
      console.error('upload: read storage_config failed', configError);
      return fail('Could not load storage settings', 500);
    }
    const rowsByProvider: Record<string, Row> = {};
    for (const row of (Array.isArray(rows) ? rows : []) as Row[]) {
      rowsByProvider[text(row.provider)] = row;
    }

    const s3Configs: Partial<Record<'r2' | 'b2', S3Config>> = {};
    for (const provider of ['r2', 'b2'] as const) {
      const row = rowsByProvider[provider];
      if (!row) continue;
      const cfg: S3Config = {
        provider,
        accountId: text(row.account_id),
        bucket: text(row.bucket),
        publicBase: text(row.public_base_url).replace(/\/+$/, ''),
        accessKeyId: text(row.access_key_id),
        secretAccessKey: text(row.secret_access_key),
      };
      if (cfg.accountId && cfg.bucket && cfg.publicBase && cfg.accessKeyId && cfg.secretAccessKey) {
        s3Configs[provider] = cfg;
      }
    }
    const clRow = rowsByProvider['cloudinary'];
    const clConfig: CloudinaryConfig | null = clRow &&
      text(clRow.cloud_name) && text(clRow.api_key) && text(clRow.api_secret)
      ? {
        cloudName: text(clRow.cloud_name),
        apiKey: text(clRow.api_key),
        apiSecret: text(clRow.api_secret),
      }
      : null;

    const configuredProviders = PROVIDER_ORDER.filter((p) =>
      p === 'cloudinary' ? !!clConfig : !!s3Configs[p as 'r2' | 'b2']
    );

    function pickProvider(requested: string): Provider | null {
      const name = requested.toLowerCase();
      if (name) {
        if (name === 'r2' || name === 'b2') return s3Configs[name] ? name : null;
        if (name === 'cloudinary') return clConfig ? 'cloudinary' : null;
        return null;
      }
      return configuredProviders[0] ?? null;
    }

    if (action === 'presign') {
      const rawKey = text(payload.key);
      if (!rawKey) return fail('File key is required');
      let encoded: string;
      try {
        encoded = safeKey(rawKey);
      } catch (error) {
        return fail((error as Error).message || 'Invalid file key');
      }
      const provider = pickProvider(text(payload.provider));
      if (!provider) {
        return fail('No storage is configured. Save the settings in the Storage tab first.', 400);
      }

      if (provider === 'cloudinary') {
        const cfg = clConfig!;
        const resourceType = cloudinaryResourceType(rawKey);
        const cleanKey = rawKey.replace(/^\/+/, '');
        const extMatch = cleanKey.match(/(\.[^./]+)$/);
        const ext = extMatch ? extMatch[1].toLowerCase() : '';
        const publicId = resourceType === 'raw' || !ext ? cleanKey : cleanKey.slice(0, -ext.length);
        const timestamp = Math.floor(Date.now() / 1000);
        const signature = await sha1Hex(`public_id=${publicId}&timestamp=${timestamp}${cfg.apiSecret}`);
        const urlPath = resourceType === 'raw' || !ext ? encodeKey(publicId) : `${encodeKey(publicId)}${ext}`;
        return ok({
          provider: 'cloudinary',
          key: rawKey,
          method: 'POST',
          uploadUrl: `https://api.cloudinary.com/v1_1/${encodeURIComponent(cfg.cloudName)}/${resourceType}/upload`,
          fields: {
            api_key: cfg.apiKey,
            timestamp: String(timestamp),
            public_id: publicId,
            signature,
          },
          publicUrl: `https://res.cloudinary.com/${encodeURIComponent(cfg.cloudName)}/${resourceType}/upload/${urlPath}`,
        });
      }

      const cfg = s3Configs[provider]!;
      const client = buildS3Client(cfg);
      const endpoint = `${s3BaseUrl(cfg)}/${encoded}`;
      const signed = await client.sign(endpoint, {
        method: 'PUT',
        aws: { signQuery: true },
      });
      return ok({
        provider,
        key: rawKey,
        method: 'PUT',
        uploadUrl: signed.url,
        publicUrl: `${cfg.publicBase}/${encoded}`,
      });
    }

    if (action === 'list_objects') {
      const prefix = text(payload.prefix);
      const requested = text(payload.provider);
      const providers = requested ? PROVIDER_ORDER.filter((p) => p === pickProvider(requested)) : configuredProviders;
      if (!providers.length) {
        return ok({ objects: [], errors: [] });
      }
      const objects: StorageObject[] = [];
      const errors: string[] = [];
      for (const provider of providers) {
        try {
          if (provider === 'cloudinary') {
            if (clConfig) objects.push(...await listCloudinary(clConfig, prefix));
          } else {
            const cfg = s3Configs[provider as 'r2' | 'b2'];
            if (cfg) objects.push(...await listS3(cfg, buildS3Client(cfg), prefix));
          }
        } catch (error) {
          errors.push((error as Error).message || `Could not list ${provider} files.`);
        }
      }
      return ok({ objects, errors, prefix });
    }

    if (action === 'setup_cors') {
      const requested = text(payload.provider);
      const provider = requested.toLowerCase() === 'b2' ? 'b2' : requested.toLowerCase() === 'r2' ? 'r2' : null;
      if (provider === 'b2') {
        return fail('Browser uploads on B2 depend on the bucket CORS rules. Set them in the Backblaze B2 dashboard (bucket > CORS rules): allow GET, HEAD and PUT for all origins.');
      }
      const cfg = s3Configs[provider ?? 'r2'] ?? s3Configs.r2 ?? s3Configs.b2;
      if (!cfg) return fail('R2 is not configured. Save the R2 settings first.', 400);
      if (cfg.provider !== 'r2') {
        return fail('Bucket CORS for B2 is set in the Backblaze B2 dashboard.', 400);
      }
      const client = buildS3Client(cfg);
      const res = await client.fetch(`${s3BaseUrl(cfg)}?cors`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/xml' },
        body: s3CorsXml(),
      });
      if (!res.ok) {
        const message = await res.text().catch(() => '');
        console.error('upload: setup_cors failed', res.status, message.slice(0, 400));
        return fail(`Could not set bucket CORS (HTTP ${res.status}). Check the R2 API token permissions.`);
      }
      return ok(true);
    }

    return fail(`Unknown action: ${action || '(empty)'}`, 400);
  } catch (error) {
    console.error('upload: unexpected error', error);
    return fail((error as Error).message || 'Server error', 500);
  }
});
