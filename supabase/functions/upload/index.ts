// Atlas R2 upload helper.
//
// The admin panel and the web bulk uploader use this function to get a
// short-lived signed PUT URL for Cloudflare R2, then upload the file directly
// to R2. R2 credentials never leave Supabase.
//
// POST /functions/v1/upload
//   headers: x-admin-password: <admin password>
//   body:    { "action": "...", "payload": { ... } }
//
// Actions:
//   presign      -> { key, contentType }    returns { uploadUrl, publicUrl, key }
//   setup_cors   -> none                    sets bucket CORS for browser uploads
//   list_objects -> { prefix? }             returns { objects: [{ key, publicUrl, size, lastModified }] }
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
    const { data: config, error: configError } = await supabase
      .from('r2_config')
      .select('*')
      .eq('id', 1)
      .maybeSingle();
    if (configError) {
      console.error('upload: read r2_config failed', configError);
      return fail('Could not load R2 settings', 500);
    }
    const accountId = text(config?.account_id);
    const bucket = text(config?.bucket);
    const publicBase = text(config?.public_base_url).replace(/\/+$/, '');
    const accessKeyId = text(config?.access_key_id);
    const secretAccessKey = text(config?.secret_access_key);
    if (!accountId || !bucket || !publicBase || !accessKeyId || !secretAccessKey) {
      return fail('R2 is not configured. Save the R2 settings in the bulk upload page first.', 400);
    }

    const client = new AwsClient({
      accessKeyId,
      secretAccessKey,
      service: 's3',
      region: 'auto',
    });

    if (action === 'presign') {
      const rawKey = text(payload.key);
      if (!rawKey) return fail('File key is required');
      let encoded: string;
      try {
        encoded = safeKey(rawKey);
      } catch (error) {
        return fail((error as Error).message || 'Invalid file key');
      }
      const endpoint = `https://${accountId}.r2.cloudflarestorage.com/${encodeURIComponent(bucket)}/${encoded}`;
      const signed = await client.sign(endpoint, {
        method: 'PUT',
        aws: { signQuery: true },
      });
      return ok({
        key: rawKey,
        uploadUrl: signed.url,
        publicUrl: `${publicBase}/${encoded}`,
      });
    }

    if (action === 'list_objects') {
      const prefix = text(payload.prefix);
      const objects: Array<{ key: string; publicUrl: string; size: number; lastModified: string }> = [];
      let continuationToken = '';
      let pages = 0;
      while (pages < 10) {
        pages++;
        const listUrl = new URL(`https://${accountId}.r2.cloudflarestorage.com/${encodeURIComponent(bucket)}`);
        listUrl.searchParams.set('list-type', '2');
        listUrl.searchParams.set('max-keys', '1000');
        if (prefix) listUrl.searchParams.set('prefix', prefix);
        if (continuationToken) listUrl.searchParams.set('continuation-token', continuationToken);
        const res = await client.fetch(listUrl.toString(), { method: 'GET' });
        if (!res.ok) {
          const message = await res.text().catch(() => '');
          console.error('upload: list_objects failed', res.status, message.slice(0, 400));
          return fail(`Could not list the R2 bucket (HTTP ${res.status}). Check the R2 API token permissions.`, 400);
        }
        const xml = await res.text();
        const blocks = xml.match(/<Contents>[\s\S]*?<\/Contents>/g) ?? [];
        for (const block of blocks) {
          const key = xmlTag(block, 'Key');
          if (!key || key.endsWith('/')) continue;
          objects.push({
            key,
            publicUrl: `${publicBase}/${key.split('/').map(encodeURIComponent).join('/')}`,
            size: Number(xmlTag(block, 'Size') || 0),
            lastModified: xmlTag(block, 'LastModified'),
          });
        }
        if (!/<IsTruncated>true<\/IsTruncated>/i.test(xml)) break;
        continuationToken = xmlTag(xml, 'NextContinuationToken');
        if (!continuationToken) break;
      }
      return ok({ objects, prefix });
    }

    if (action === 'setup_cors') {
      const corsXml = [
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
      const res = await client.fetch(
        `https://${accountId}.r2.cloudflarestorage.com/${encodeURIComponent(bucket)}?cors`,
        {
          method: 'PUT',
          headers: { 'Content-Type': 'application/xml' },
          body: corsXml,
        },
      );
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
