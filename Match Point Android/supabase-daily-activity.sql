-- Daily activity log for DAU / retention. Run once in the Supabase SQL editor.
-- The app writes at most one row per installation per day (primary key de-duplicates).

create table if not exists public.daily_activity (
  installation_id text not null,
  day             date not null,
  user_id         uuid not null,
  app_version     text,
  created_at      timestamptz not null default now(),
  primary key (installation_id, day)
);

alter table public.daily_activity enable row level security;

grant insert on public.daily_activity to authenticated;

-- The app (anonymous-auth user) may only add rows for itself; it cannot read or edit them.
drop policy if exists "insert own activity" on public.daily_activity;
create policy "insert own activity" on public.daily_activity
  for insert to authenticated
  with check (user_id = auth.uid());

-- ---- Queries to run in the SQL editor (they bypass RLS) ----
-- Daily active installations, last 30 days:
--   select day, count(*) as dau from public.daily_activity
--   where day >= current_date - 30 group by day order by day;
--
-- Weekly / monthly actives:
--   select count(distinct installation_id) from public.daily_activity where day >= current_date - 7;
--   select count(distinct installation_id) from public.daily_activity where day >= current_date - 30;
--
-- DAU by app version:
--   select day, app_version, count(*) from public.daily_activity
--   where day >= current_date - 14 group by 1, 2 order by 1, 2;
