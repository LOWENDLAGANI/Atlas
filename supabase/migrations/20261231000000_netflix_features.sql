-- Netflix-style features:
-- 1. Trailers and intro ranges for skip-intro.
-- 2. Viewer profiles. My List, history and progress are scoped per profile.
--
-- Existing rows are moved to one default "Main" profile for each user.

-- ---------------------------------------------------------------------------
-- Trailers and intros
-- ---------------------------------------------------------------------------

alter table public.items
    add column if not exists trailer_url text;
alter table public.items
    add column if not exists intro_start_ms bigint
        check (intro_start_ms is null or intro_start_ms >= 0);
alter table public.items
    add column if not exists intro_end_ms bigint
        check (intro_end_ms is null or intro_end_ms >= 0);

alter table public.episodes
    add column if not exists intro_start_ms bigint
        check (intro_start_ms is null or intro_start_ms >= 0);
alter table public.episodes
    add column if not exists intro_end_ms bigint
        check (intro_end_ms is null or intro_end_ms >= 0);

-- ---------------------------------------------------------------------------
-- Profiles
-- ---------------------------------------------------------------------------

create table if not exists public.profiles (
    id         uuid        primary key,
    user_id    uuid        not null references auth.users (id) on delete cascade,
    name       text        not null,
    -- Avatar color key used by the app: champagne, mist, sage, coral or lilac.
    color      text        not null default 'champagne',
    created_at bigint      not null default 0,
    unique (user_id, name)
);

create index if not exists profiles_user_created_idx
    on public.profiles (user_id, created_at);

alter table public.profiles enable row level security;
revoke all on public.profiles from public, anon;
grant select, insert, update, delete on public.profiles to authenticated;

drop policy if exists "users manage own profiles" on public.profiles;
create policy "users manage own profiles"
    on public.profiles for all
    to authenticated
    using (auth.uid() = user_id)
    with check (auth.uid() = user_id);

comment on table public.profiles is 'Viewer profiles per account. Watchlist, history and progress are scoped per profile.';

-- ---------------------------------------------------------------------------
-- Library per profile
-- ---------------------------------------------------------------------------

alter table public.watchlist
    add column if not exists profile_id uuid references public.profiles (id) on delete cascade;
alter table public.history
    add column if not exists profile_id uuid references public.profiles (id) on delete cascade;

-- One default profile for every existing user.
insert into public.profiles (id, user_id, name, color, created_at)
select gen_random_uuid(), u.id, 'Main', 'champagne', 0
from auth.users u
where not exists (select 1 from public.profiles p where p.user_id = u.id)
on conflict do nothing;

-- Move existing rows to that profile.
update public.watchlist w
set profile_id = (
    select p.id from public.profiles p
    where p.user_id = w.user_id
    order by p.created_at, p.id
    limit 1
)
where w.profile_id is null;

update public.history h
set profile_id = (
    select p.id from public.profiles p
    where p.user_id = h.user_id
    order by p.created_at, p.id
    limit 1
)
where h.profile_id is null;

-- Rows without a user (should not exist) cannot be kept once profile_id is required.
delete from public.watchlist where profile_id is null;
delete from public.history where profile_id is null;

alter table public.watchlist alter column profile_id set not null;
alter table public.history alter column profile_id set not null;

alter table public.watchlist drop constraint if exists watchlist_pkey;
alter table public.watchlist add primary key (user_id, profile_id, item_id);

alter table public.history drop constraint if exists history_pkey;
alter table public.history add primary key (user_id, profile_id, item_id, episode_id);

create index if not exists watchlist_profile_added_idx
    on public.watchlist (profile_id, added_at desc);
create index if not exists history_profile_updated_idx
    on public.history (profile_id, updated_at desc);

-- ---------------------------------------------------------------------------
-- Feed: add trailer and intro fields
-- ---------------------------------------------------------------------------

create or replace view public.catalog_feed
with (security_invoker = true) as
select
    'Atlas'::text as title,
    jsonb_build_object(
        'version', 1,
        'title', 'Atlas',
        -- null: every source carries an absolute URL (see resolve() in Playback.kt).
        'serverBaseUrl', null,
        'items', coalesce(
            jsonb_agg(
                jsonb_build_object(
                    'id', i.id,
                    'title', i.title,
                    'category', i.category,
                    'genres', to_jsonb(i.genres),
                    'synopsis', i.synopsis,
                    'tagline', i.tagline,
                    'year', i.year,
                    'rating', i.rating,
                    'durationMinutes', i.duration_minutes,
                    'posterUrl', i.poster_url,
                    'backdropUrl', i.backdrop_url,
                    'featured', i.featured,
                    'trailerUrl', i.trailer_url,
                    'introStartMs', i.intro_start_ms,
                    'introEndMs', i.intro_end_ms,
                    'sources', coalesce((
                        select jsonb_agg(
                                   jsonb_build_object(
                                       'url', s.url,
                                       'format', s.format,
                                       'hostedOnServer', s.hosted_on_server,
                                       'label', s.label
                                   )
                                   order by s.sort_order, s.id
                               )
                        from public.sources s
                        where s.item_id = i.id
                    ), '[]'::jsonb),
                    'episodes', coalesce((
                        select jsonb_agg(
                                   jsonb_build_object(
                                       'id', e.id,
                                       'title', e.title,
                                       'season', e.season,
                                       'number', e.number,
                                       'synopsis', e.synopsis,
                                       'durationMinutes', e.duration_minutes,
                                       'introStartMs', e.intro_start_ms,
                                       'introEndMs', e.intro_end_ms,
                                       'thumbnailUrl', e.thumbnail_url,
                                       'sources', coalesce((
                                           select jsonb_agg(
                                                      jsonb_build_object(
                                                          'url', es.url,
                                                          'format', es.format,
                                                          'hostedOnServer', es.hosted_on_server,
                                                          'label', es.label
                                                      )
                                                      order by es.sort_order, es.id
                                                  )
                                           from public.sources es
                                           where es.episode_id = e.id
                                       ), '[]'::jsonb)
                                   )
                                   order by e.season, e.number
                               )
                        from public.episodes e
                        where e.item_id = i.id
                    ), '[]'::jsonb)
                )
                order by i.featured desc, i.sort_order, i.title
            ),
            '[]'::jsonb
        )
    ) as feed
from public.items i;

grant select on public.catalog_feed to anon, authenticated;
