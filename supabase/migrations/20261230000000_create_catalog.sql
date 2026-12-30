-- Atlas catalog schema.
--
-- The Android client consumes ONE json document from the `catalog` edge function:
--   { version, title, serverBaseUrl, items: [ { ..., sources: [...], episodes: [ { ..., sources: [...] } ] } ] }
-- The tables below are the source of truth; `public.catalog_feed` assembles that document.

-- ---------------------------------------------------------------------------
-- Tables
-- ---------------------------------------------------------------------------

create table if not exists public.items (
    id               text        primary key,
    title            text        not null,
    -- Mirrors MediaCategory in app/src/main/java/com/atlas/stream/data/model/Catalog.kt
    category         text        not null
                                 check (category in ('ANIME', 'MOVIE', 'SERIES', 'VIDEO')),
    genres           text[]      not null default '{}',
    synopsis         text        not null default '',
    tagline          text,
    year             integer     check (year is null or year between 1900 and 2100),
    rating           numeric(3, 1) check (rating is null or (rating >= 0 and rating <= 10)),
    duration_minutes integer     check (duration_minutes is null or duration_minutes > 0),
    poster_url       text,
    backdrop_url     text,
    featured         boolean     not null default false,
    sort_order       integer     not null default 0,
    created_at       timestamptz not null default now(),
    updated_at       timestamptz not null default now()
);

create table if not exists public.episodes (
    id               text        primary key,
    item_id          text        not null references public.items (id) on delete cascade,
    title            text        not null,
    season           integer     not null default 1 check (season > 0),
    number           integer     not null default 1 check (number > 0),
    synopsis         text        not null default '',
    duration_minutes integer     check (duration_minutes is null or duration_minutes > 0),
    thumbnail_url    text,
    created_at       timestamptz not null default now(),
    updated_at       timestamptz not null default now(),
    unique (item_id, season, number)
);

-- A playable source belongs to either an item (movies/videos) or an episode (series/anime).
create table if not exists public.sources (
    id               bigint      generated always as identity primary key,
    item_id          text        references public.items (id) on delete cascade,
    episode_id       text        references public.episodes (id) on delete cascade,
    url              text        not null,
    -- Mirrors StreamFormat in Catalog.kt
    format           text        not null default 'AUTO'
                                 check (format in ('AUTO', 'MP4', 'HLS', 'DASH')),
    hosted_on_server boolean     not null default false,
    label            text,
    sort_order       integer     not null default 0,
    created_at       timestamptz not null default now(),
    constraint sources_owner_check check (
        (item_id is not null and episode_id is null)
        or (item_id is null and episode_id is not null)
    )
);

create index if not exists episodes_item_id_idx on public.episodes (item_id);
create index if not exists episodes_item_order_idx on public.episodes (item_id, season, number);
create index if not exists sources_item_id_idx on public.sources (item_id);
create index if not exists sources_episode_id_idx on public.sources (episode_id);
create index if not exists items_category_idx on public.items (category);

-- Keep updated_at honest without touching it from the client.
create or replace function public.touch_updated_at()
returns trigger
language plpgsql
as $$
begin
    new.updated_at = now();
    return new;
end;
$$;

drop trigger if exists items_touch_updated_at on public.items;
create trigger items_touch_updated_at
    before update on public.items
    for each row execute function public.touch_updated_at();

drop trigger if exists episodes_touch_updated_at on public.episodes;
create trigger episodes_touch_updated_at
    before update on public.episodes
    for each row execute function public.touch_updated_at();

-- ---------------------------------------------------------------------------
-- Row level security
--
-- Atlas is a curated, viewer-only catalog: anonymous viewers read, only the
-- service role (dashboard, edge function, SQL) writes. No write policy is
-- created, so anon/authenticated can never mutate the catalog.
-- ---------------------------------------------------------------------------

alter table public.items    enable row level security;
alter table public.episodes enable row level security;
alter table public.sources  enable row level security;

drop policy if exists "catalog items are public" on public.items;
create policy "catalog items are public"
    on public.items for select
    to anon, authenticated
    using (true);

drop policy if exists "catalog episodes are public" on public.episodes;
create policy "catalog episodes are public"
    on public.episodes for select
    to anon, authenticated
    using (true);

drop policy if exists "catalog sources are public" on public.sources;
create policy "catalog sources are public"
    on public.sources for select
    to anon, authenticated
    using (true);

-- ---------------------------------------------------------------------------
-- Feed assembly
--
-- security_invoker makes the view run with the caller's permissions, so RLS
-- still applies. Without it the view would run as its owner and bypass it.
-- `coalesce(..., '[]'::jsonb)` keeps the arrays present so the Kotlin
-- serializers always see [] rather than a missing key.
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

comment on view public.catalog_feed is
    'Single-row view returning the catalog document consumed by the Atlas Android app.';

-- The view runs with security_invoker, so the caller needs SELECT on the view,
-- and the underlying tables are covered by the RLS policies above.
grant select on public.catalog_feed to anon, authenticated;
