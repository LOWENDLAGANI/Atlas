// Uploads a file (video, HLS/DASH segments, poster, thumbnail) to a Cloudflare R2
// bucket over the S3-compatible API, then prints the public HTTPS URL to put in
// the Atlas catalog (items / episodes / sources tables in Supabase).
//
// Needs these environment variables:
//   R2_ACCOUNT_ID       Cloudflare account ID
//   R2_ACCESS_KEY_ID    R2 API token access key ID (R2 > Manage R2 API Tokens)
//   R2_SECRET_ACCESS_KEY  R2 API token secret access key
//   R2_BUCKET           bucket name
//   R2_PUBLIC_BASE_URL  public base URL of the bucket, e.g. https://pub-xxxx.r2.dev
//                       or your custom domain, e.g. https://media.example.com
//
// Run: node tools/r2_upload.mjs <local-file> [key]
//
// If [key] is omitted, the file name is used. For HLS, upload the whole folder:
// use keys like "movies/my-movie/master.m3u8" so the relative segment paths work.

import { readFileSync, statSync } from 'node:fs';
import { basename } from 'node:path';
import { AwsClient } from 'aws4fetch';

const file = process.argv[2];
if (!file) {
  console.error('usage: node tools/r2_upload.mjs <local-file> [key]');
  process.exit(1);
}

const accountId = process.env.R2_ACCOUNT_ID;
const accessKeyId = process.env.R2_ACCESS_KEY_ID;
const secretAccessKey = process.env.R2_SECRET_ACCESS_KEY;
const bucket = process.env.R2_BUCKET;
const publicBase = process.env.R2_PUBLIC_BASE_URL;

const missing = [
  ['R2_ACCOUNT_ID', accountId],
  ['R2_ACCESS_KEY_ID', accessKeyId],
  ['R2_SECRET_ACCESS_KEY', secretAccessKey],
  ['R2_BUCKET', bucket],
  ['R2_PUBLIC_BASE_URL', publicBase],
].filter(([, v]) => !v).map(([k]) => k);

if (missing.length > 0) {
  console.error(`Set these environment variables first: ${missing.join(', ')}`);
  process.exit(1);
}

const key = (process.argv[3] ?? basename(file)).replace(/^\/+/, '');
const size = statSync(file).size;

const contentType = (() => {
  const lower = file.toLowerCase();
  if (lower.endsWith('.mp4')) return 'video/mp4';
  if (lower.endsWith('.m3u8')) return 'application/vnd.apple.mpegurl';
  if (lower.endsWith('.ts')) return 'video/mp2t';
  if (lower.endsWith('.m4s')) return 'video/iso.segment';
  if (lower.endsWith('.mpd')) return 'application/dash+xml';
  if (lower.endsWith('.jpg') || lower.endsWith('.jpeg')) return 'image/jpeg';
  if (lower.endsWith('.png')) return 'image/png';
  if (lower.endsWith('.webp')) return 'image/webp';
  return 'application/octet-stream';
})();

console.log(`uploading ${basename(file)} (${(size / 1024 / 1024).toFixed(1)} MB) to r2://${bucket}/${key}...`);

const client = new AwsClient({ accessKeyId, secretAccessKey, service: 's3', region: 'auto' });
const endpoint = `https://${accountId}.r2.cloudflarestorage.com/${bucket}/${key.split('/').map(encodeURIComponent).join('/')}`;

const res = await client.fetch(endpoint, {
  method: 'PUT',
  headers: { 'Content-Type': contentType },
  body: readFileSync(file),
});

if (!res.ok) {
  const text = await res.text().catch(() => '');
  console.error(`upload failed: HTTP ${res.status} ${text.slice(0, 400)}`);
  process.exit(1);
}

const url = `${publicBase.replace(/\/+$/, '')}/${key.split('/').map(encodeURIComponent).join('/')}`;
console.log(`uploaded.\nPublic URL: ${url}`);
