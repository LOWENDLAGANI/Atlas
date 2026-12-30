-- Atlas in-app update config.
--
-- One row (id = 1) holds the newest published app version. The Android app
-- reads it on start through PostgREST and compares latest_version_code with its
-- own versionCode. The admin panel reads and writes it through the `admin`
-- edge function (service role). `required = true` blocks the app until update.

create table if not exists public.app_config (
    id                  smallint    primary key check (id = 1),
    latest_version_code integer     not null default 1 check (latest_version_code > 0),
    latest_version_name text        not null default '1.0.0',
    update_url          text        not null default '',
    notes               text        not null default '',
    required            boolean     not null default false,
    updated_at          timestamptz not null default now()
);

insert into public.app_config (id, latest_version_code, latest_version_name, update_url, notes, required)
values (1, 1, '1.0.0', '', '', false)
on conflict (id) do nothing;

alter table public.app_config enable row level security;

-- Public read only. Writes happen through the `admin` edge function (service role).
revoke all on public.app_config from public, anon, authenticated;
grant select on public.app_config to anon, authenticated;

drop policy if exists "app config is public" on public.app_config;
create policy "app config is public"
    on public.app_config for select
    to anon, authenticated
    using (true);

drop trigger if exists app_config_touch_updated_at on public.app_config;
create trigger app_config_touch_updated_at
    before update on public.app_config
    for each row execute function public.touch_updated_at();

comment on table public.app_config is
    'Single-row table with the latest Atlas app version and update mode (optional or required).';
