-- Menus found on the open web for a restaurant chain (dish, section, price), read by the AI from pages whose robots.txt
-- allows it; cached a week. Server-only (the app gets them through the api function).
create table if not exists public.restaurant_menus (
  name text primary key,              -- chain display name as the app sends it
  items jsonb not null default '[]',  -- [{section, name, price, note}]
  source_url text,
  source_title text,
  fetched_at timestamptz not null default now()
);
alter table public.restaurant_menus enable row level security;
revoke all on public.restaurant_menus from anon, authenticated;
