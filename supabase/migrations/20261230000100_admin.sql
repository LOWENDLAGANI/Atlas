-- Atlas admin panel backend.
--
-- The admin panel in the Android app sends its password in the `x-admin-password`
-- header to the `admin` edge function. The edge function runs with the service role
-- and calls the two security-definer functions below to check and change the password.
-- The password is stored only as a bcrypt hash in `public.admin_config`.

create schema if not exists extensions;
create extension if not exists pgcrypto with schema extensions;

create table if not exists public.admin_config (
    id            smallint    primary key check (id = 1),
    password_hash text        not null,
    updated_at    timestamptz not null default now()
);

-- No RLS policies: only the service role (edge function, SQL editor) can read this table.
alter table public.admin_config enable row level security;
revoke all on public.admin_config from public, anon, authenticated;

-- Initial admin password: Atlas-Admin-2026!
-- Change it from the admin panel (Profile > Change password) right after the first login.
insert into public.admin_config (id, password_hash)
values (1, extensions.crypt('Atlas-Admin-2026!', extensions.gen_salt('bf', 10)))
on conflict (id) do nothing;

create or replace function public.admin_check_password(p_password text)
returns boolean
language sql
security definer
set search_path = ''
as $$
    select coalesce(
        (select password_hash = extensions.crypt(p_password, password_hash)
           from public.admin_config
          where id = 1),
        false
    );
$$;

create or replace function public.admin_set_password(p_new_password text)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
    if p_new_password is null or length(p_new_password) < 8 then
        raise exception 'Password must be at least 8 characters';
    end if;

    insert into public.admin_config (id, password_hash, updated_at)
    values (1, extensions.crypt(p_new_password, extensions.gen_salt('bf', 10)), now())
    on conflict (id) do update
        set password_hash = excluded.password_hash,
            updated_at    = now();
end;
$$;

revoke all on function public.admin_check_password(text) from public, anon, authenticated;
revoke all on function public.admin_set_password(text) from public, anon, authenticated;
grant execute on function public.admin_check_password(text) to service_role;
grant execute on function public.admin_set_password(text) to service_role;

comment on table public.admin_config is
    'Single-row table with the bcrypt hash of the Atlas admin panel password.';
