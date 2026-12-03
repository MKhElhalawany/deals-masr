-- The OpenStreetMap restaurants directory is replaced by restaurant OFFERS read only from each restaurant's official website.
drop function if exists public.restaurant_branches(text, double precision, double precision);
drop function if exists public.restaurant_chains(double precision, double precision, text, text, text, boolean, int);
drop function if exists public.km(double precision, double precision, double precision, double precision);
drop table if exists public.restaurant_menus;
drop table if exists public.restaurants;

-- official sites (found once on Google Egypt, kept; can be fixed by hand)
create table if not exists public.restaurant_brands (
  brand text primary key,           -- "KFC"
  brand_ar text not null,           -- "كنتاكي"
  site text,                        -- https://www.example.com (official site, root)
  logo text,
  offer_pages text[] not null default '{}',   -- pages on the official site that list offers (refreshed weekly)
  pages_at timestamptz,
  checked_at timestamptz,
  last_result text
);
create table if not exists public.restaurant_offers (
  id text primary key,              -- brand + title hash
  brand text not null references public.restaurant_brands (brand) on delete cascade,
  title text not null,
  items text,                       -- what the offer contains
  price numeric,
  old_price numeric,
  image text,                       -- the offer picture from the official site
  url text not null,                -- link to the offer on the official site
  first_seen timestamptz not null default now(),
  seen_at timestamptz not null default now(),
  active boolean not null default true
);
create index if not exists restaurant_offers_active_idx on public.restaurant_offers (active, seen_at desc);

alter table public.restaurant_brands enable row level security;
alter table public.restaurant_offers enable row level security;
drop policy if exists restaurant_brands_read on public.restaurant_brands;
create policy restaurant_brands_read on public.restaurant_brands for select to anon, authenticated using (true);
drop policy if exists restaurant_offers_read on public.restaurant_offers;
create policy restaurant_offers_read on public.restaurant_offers for select to anon, authenticated using (active);
