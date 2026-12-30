// Runs the `catalog` edge function against a mock PostgREST that returns the
// document produced by public.catalog_feed, then asserts the HTTP contract the
// Android app relies on.
//
// Run: deno run --allow-net --allow-env --allow-read --allow-write tools/verify_function.ts
//
// A real `supabase functions serve` needs Docker; this exercises the handler
// logic (method handling, CORS, error paths, payload passthrough) without it.

const POSTGREST_PORT = 54399;
const FUNCTION_PORT = 8000;

// Prefer the document public.catalog_feed actually produced (written by
// tools/verify_supabase.mjs). Fall back to a small inline fixture with the same shape.
const feedPath = Deno.env.get('ATLAS_FEED') ??
  `${Deno.env.get('TEMP') ?? Deno.env.get('TMPDIR') ?? '/tmp'}/atlas_feed.json`;

let catalog: Record<string, unknown>;
let feedSource: string;

try {
  catalog = JSON.parse(await Deno.readTextFile(feedPath));
  feedSource = `catalog_feed output (${feedPath})`;
} catch {
  catalog = {
    version: 1,
    title: 'Atlas',
    serverBaseUrl: null,
    items: [
      {
        id: 'sample-movie',
        title: 'Sample Movie',
        category: 'MOVIE',
        genres: ['Drama'],
        synopsis: 'A movie.',
        featured: true,
        sources: [
          { url: 'https://media.example.com/movie/master.m3u8', format: 'HLS', hostedOnServer: false, label: 'Adaptive' },
        ],
        episodes: [],
      },
      {
        id: 'sample-series',
        title: 'Sample Series',
        category: 'SERIES',
        genres: ['Drama'],
        synopsis: 'A series.',
        featured: false,
        sources: [],
        episodes: [
          {
            id: 'sample-series-e1',
            title: 'Pilot',
            season: 1,
            number: 1,
            synopsis: 'First episode.',
            sources: [
              { url: 'https://media.example.com/series/e1/master.m3u8', format: 'HLS', hostedOnServer: false, label: 'Adaptive' },
            ],
          },
        ],
      },
    ],
  };
  feedSource = 'inline test fixture';
}

console.log(`feed source: ${feedSource}`);

// The view returns one row: { feed: <catalog document> }.
const feedRow = { feed: catalog };

let postgrestHits: string[] = [];

const postgrest = Deno.serve(
  { port: POSTGREST_PORT, onListen: () => {} },
  (req: Request) => {
    const url = new URL(req.url);
    postgrestHits.push(`${req.method} ${url.pathname}${url.search}`);

    // postgrest-js asks for a single object via this Accept header.
    const wantsObject = (req.headers.get('accept') ?? '').includes(
      'vnd.pgrst.object',
    );

    if (url.pathname !== '/rest/v1/catalog_feed') {
      return new Response(JSON.stringify({ message: 'not found' }), {
        status: 404,
        headers: { 'Content-Type': 'application/json' },
      });
    }

    return new Response(JSON.stringify(wantsObject ? feedRow : [feedRow]), {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    });
  },
);

Deno.env.set('SUPABASE_URL', `http://127.0.0.1:${POSTGREST_PORT}`);
Deno.env.set('SUPABASE_ANON_KEY', 'test-anon-key');

// Importing the function module starts its Deno.serve listener.
await import('../supabase/functions/catalog/index.ts');
await new Promise((r) => setTimeout(r, 300));

const base = `http://127.0.0.1:${FUNCTION_PORT}`;
let failures = 0;

function check(label: string, ok: boolean, detail = '') {
  if (ok) {
    console.log(`  PASS  ${label}`);
  } else {
    failures++;
    console.log(`  FAIL  ${label}${detail ? ` -- ${detail}` : ''}`);
  }
}

const expectedItems = (catalog.items as unknown[]).length;

console.log('[1] GET /catalog');
const res = await fetch(`${base}/`, { method: 'GET' });
const bodyText = await res.text();
check('status is 200', res.status === 200, String(res.status));
check(
  'content-type is JSON',
  (res.headers.get('content-type') ?? '').includes('application/json'),
  res.headers.get('content-type') ?? '',
);
check(
  'cache-control is set',
  (res.headers.get('cache-control') ?? '').includes('max-age'),
  res.headers.get('cache-control') ?? '',
);
check(
  'CORS allows any origin',
  res.headers.get('access-control-allow-origin') === '*',
  res.headers.get('access-control-allow-origin') ?? '',
);

const feed = JSON.parse(bodyText);
check('version is 1', feed.version === 1, String(feed.version));
check('title is Atlas', feed.title === 'Atlas', String(feed.title));
check('serverBaseUrl is null', feed.serverBaseUrl === null);
check(`${expectedItems} items returned`, feed.items?.length === expectedItems, String(feed.items?.length));

const first = feed.items?.[0];
check('items carry sources/episodes arrays', Array.isArray(first?.sources) && Array.isArray(first?.episodes));
const episodic = feed.items.find((i: { category: string }) => i.category === 'SERIES' || i.category === 'ANIME');
if (expectedItems > 0) {
  check('episodes are nested with sources', episodic?.episodes?.[0]?.sources?.length > 0);
}

console.log('\n[2] postgrest call');
check(
  'queried the catalog_feed view with select=feed',
  postgrestHits.some((h) => h.includes('/rest/v1/catalog_feed') && h.includes('select=feed')),
  postgrestHits.join(' | '),
);

console.log('\n[3] other methods');
const options = await fetch(`${base}/`, { method: 'OPTIONS' });
check('OPTIONS returns 204', options.status === 204, String(options.status));
check(
  'preflight advertises methods',
  (options.headers.get('access-control-allow-methods') ?? '').includes('GET'),
  options.headers.get('access-control-allow-methods') ?? '',
);

const post = await fetch(`${base}/`, { method: 'POST', body: '{}' });
check('POST returns 405', post.status === 405, String(post.status));

const head = await fetch(`${base}/`, { method: 'HEAD' });
check('HEAD is accepted', head.status === 200, String(head.status));

console.log('\n[4] failure paths');
// Point at a dead port to simulate the database being unreachable.
Deno.env.set('SUPABASE_URL', 'http://127.0.0.1:1');
const res2 = await fetch(`${base}/`);
check('still responds when the database is unreachable', res2.status === 500, String(res2.status));

console.log(`\n${failures === 0 ? 'ALL CHECKS PASSED' : `${failures} CHECK(S) FAILED`}`);

await postgrest.shutdown();
Deno.exit(failures === 0 ? 0 : 1);
