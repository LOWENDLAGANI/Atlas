-- Per-user library: watchlist and watch history live in Supabase so they follow
-- the user to any device. Every row belongs to auth.users(id) and RLS keeps each
-- user to their own rows; only the `authenticated` role has table privileges.

create table if not exists public.watchlist (
    user_id      uuid        not null references auth.users (id) on delete cascade,
    item_id      text        not null,
    title        text        not null default '',
    category     text        not null default '',
    -- Genres joined with '|', same format the app uses.
    genres       text        not null default '',
    poster_url   text,
    backdrop_url text,
    added_at     bigint      not null default 0,
    primary key (user_id, item_id)
);

create index if not exists watchlist_user_added_idx
    on public.watchlist (user_id, added_at desc);

create table if not exists public.history (
    user_id      uuid        not null references auth.users (id) on delete cascade,
    item_id      text        not null,
    -- Empty string for movies/videos; episode id for series/anime.
    episode_id   text        not null default '',
    title        text        not null default '',
    subtitle     text,
    poster_url   text,
    backdrop_url text,
    category     text        not null default '',
    position_ms  bigint      not null default 0 check (position_ms >= 0),
    duration_ms  bigint      not null default 0 check (duration_ms >= 0),
    updated_at   bigint      not null default 0,
    primary key (user_id, item_id, episode_id)
);

create index if not exists history_user_updated_idx
    on public.history (user_id, updated_at desc);

alter table public.watchlist enable row level security;
alter table public.history   enable row level security;

-- Only signed-in users touch these tables. anon has no grant and no policy.
revoke all on public.watchlist from public, anon;
revoke all on public.history   from public, anon;
grant select, insert, update, delete on public.watchlist to authenticated;
grant select, insert, update, delete on public.history   to authenticated;

drop policy if exists "users manage own watchlist" on public.watchlist;
create policy "users manage own watchlist"
    on public.watchlist for all
    to authenticated
    using (auth.uid() = user_id)
    with check (auth.uid() = user_id);

drop policy if exists "users manage own history" on public.history;
create policy "users manage own history"
    on public.history for all
    to authenticated
    using (auth.uid() = user_id)
    with check (auth.uid() = user_id);

comment on table public.watchlist is 'Per-user My List, synced across devices.';
comment on table public.history   is 'Per-user watch progress and history, synced across devices.';
