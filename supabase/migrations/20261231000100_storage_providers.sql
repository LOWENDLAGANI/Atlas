-- Storage provider settings for the admin panel and bulk uploader.
--
-- One row per provider: 'r2' (Cloudflare R2), 'b2' (Backblaze B2) and
-- 'cloudinary' (Cloudinary). Only the service role (edge functions, SQL
-- editor) can read this table. The `admin` edge function writes it, and the
-- `upload` edge function reads it to sign uploads and list files.
--
-- r2 and b2 use the S3-compatible API:
--   account_id        -> R2 account id  / B2 S3 endpoint host (s3.us-west-004.backblazeb2.com)
--   bucket            -> bucket name
--   public_base_url   -> public base URL for file links
--   access_key_id     -> R2 access key id / B2 key id
--   secret_access_key -> R2 secret / B2 application key
--
-- cloudinary uses:
--   cloud_name        -> Cloudinary cloud name
--   api_key           -> Cloudinary API key
--   api_secret        -> Cloudinary API secret

create table if not exists public.storage_config (
    provider          text        primary key check (provider in ('r2', 'b2', 'cloudinary')),
    account_id        text        not null default '',
    bucket            text        not null default '',
    public_base_url   text        not null default '',
    access_key_id     text        not null default '',
    secret_access_key text        not null default '',
    cloud_name        text        not null default '',
    api_key           text        not null default '',
    api_secret        text        not null default '',
    updated_at        timestamptz not null default now()
);

insert into public.storage_config (provider) values ('r2'), ('b2'), ('cloudinary')
on conflict (provider) do nothing;

-- Carry over the Cloudflare R2 settings saved before this table existed.
insert into public.storage_config (provider, account_id, bucket, public_base_url, access_key_id, secret_access_key)
select 'r2', account_id, bucket, public_base_url, access_key_id, secret_access_key
from public.r2_config
where id = 1
on conflict (provider) do update set
    account_id = excluded.account_id,
    bucket = excluded.bucket,
    public_base_url = excluded.public_base_url,
    access_key_id = excluded.access_key_id,
    secret_access_key = excluded.secret_access_key
where public.storage_config.account_id = ''
  and public.storage_config.bucket = ''
  and public.storage_config.secret_access_key = '';

alter table public.storage_config enable row level security;
revoke all on public.storage_config from public, anon, authenticated;

drop trigger if exists storage_config_touch_updated_at on public.storage_config;
create trigger storage_config_touch_updated_at
    before update on public.storage_config
    for each row execute function public.touch_updated_at();

comment on table public.storage_config is
    'Storage provider settings: Cloudflare R2, Backblaze B2, Cloudinary (service role only).';
