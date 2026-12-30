-- Cloudflare R2 upload settings for the interactive bulk uploader.
--
-- Only the service role (edge functions, SQL editor) can read this table.
-- The admin panel writes it through the `admin` edge function, and the
-- `upload` edge function reads it to sign short-lived upload URLs.

create table if not exists public.r2_config (
    id                smallint    primary key check (id = 1),
    account_id        text        not null default '',
    bucket            text        not null default '',
    public_base_url   text        not null default '',
    access_key_id     text        not null default '',
    secret_access_key text        not null default '',
    updated_at        timestamptz not null default now()
);

insert into public.r2_config (id) values (1) on conflict (id) do nothing;

alter table public.r2_config enable row level security;
revoke all on public.r2_config from public, anon, authenticated;

drop trigger if exists r2_config_touch_updated_at on public.r2_config;
create trigger r2_config_touch_updated_at
    before update on public.r2_config
    for each row execute function public.touch_updated_at();

comment on table public.r2_config is
    'Single-row table with Cloudflare R2 upload settings (service role only).';
