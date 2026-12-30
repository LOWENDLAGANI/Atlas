// Atlas catalog feed.
//
// One GET returns the whole catalog document the Android app consumes:
//   { version, title, serverBaseUrl, items: [ { ..., sources, episodes } ] }
//
// Deploy:  supabase functions deploy catalog --no-verify-jwt
// Local:   supabase functions serve catalog --no-verify-jwt
// Then point the app at https://<project-ref>.supabase.co/functions/v1/catalog
//
// Auth: the catalog is public read (see the RLS policies in
// supabase/migrations/20261230000000_create_catalog.sql), so this function runs
// with the anon key and no viewer token is required.

import { createClient } from 'jsr:@supabase/supabase-js@2';

const CORS_HEADERS: Record<string, string> = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type',
  'Access-Control-Allow-Methods': 'GET, HEAD, OPTIONS',
};

function jsonResponse(body: unknown, status: number, cacheControl: string): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      'Content-Type': 'application/json; charset=utf-8',
      'Cache-Control': cacheControl,
      ...CORS_HEADERS,
    },
  });
}

Deno.serve(async (req: Request): Promise<Response> => {
  if (req.method === 'OPTIONS') {
    return new Response(null, { status: 204, headers: CORS_HEADERS });
  }

  if (req.method !== 'GET' && req.method !== 'HEAD') {
    return jsonResponse({ error: 'Method not allowed' }, 405, 'no-store');
  }

  const supabaseUrl = Deno.env.get('SUPABASE_URL');
  const supabaseAnonKey = Deno.env.get('SUPABASE_ANON_KEY');

  if (!supabaseUrl || !supabaseAnonKey) {
    console.error('catalog: SUPABASE_URL / SUPABASE_ANON_KEY are not set');
    return jsonResponse({ error: 'Server is not configured' }, 500, 'no-store');
  }

  const supabase = createClient(supabaseUrl, supabaseAnonKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  // public.catalog_feed is a single-row view that assembles the nested document.
  const { data, error } = await supabase
    .from('catalog_feed')
    .select('feed')
    .single();

  if (error) {
    console.error('catalog: feed query failed', error);
    return jsonResponse({ error: 'Catalog is unavailable' }, 500, 'no-store');
  }

  const feed = (data as { feed: unknown } | null)?.feed;

  if (!feed) {
    // Nothing published yet: return a valid, empty catalog rather than an error so
    // the app shows its empty state. The app has no bundled fallback catalog.
    return jsonResponse(
      { version: 1, title: 'Atlas', serverBaseUrl: null, items: [] },
      200,
      'public, max-age=60',
    );
  }

  return jsonResponse(feed, 200, 'public, max-age=300');
});
