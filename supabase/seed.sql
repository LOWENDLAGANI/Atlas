-- Atlas seed: empty catalog.
--
-- No placeholder titles or third-party test media are shipped. The catalog tables
-- start empty; add your own titles, episodes and sources in Supabase Studio (the
-- service role), pointing at media you host yourself.
--
-- Idempotent: safe to re-run via `supabase db reset` or `supabase db push`.

begin;

truncate table public.sources, public.episodes, public.items restart identity cascade;

commit;
