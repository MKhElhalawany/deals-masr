-- Restaurants of Egypt (OpenStreetMap data, ODbL — attribution shown in the app): chains, branches, cuisine groups,
-- nearest branch to the customer. Filled weekly by the scan function (job "osm").
create table if not exists public.restaurants (
  id text primary key,                 -- "n123" / "w456" (OSM element)
  name text not null,
  name_ar text,
  name_en text,
  chain text not null,                 -- normalised chain key (all branches of «حضرموت عنتر» share it)
  chain_name text not null,            -- display name of the chain
  grp text not null default 'أخرى',    -- cuisine group (مصري / شامي ولبناني / …)
  sub text,                            -- sub type (مشاوي / كبدة وسجق / كشري …)
  cuisines text[] not null default '{}',
  kind text,                           -- restaurant / fast_food / cafe
  lat double precision not null,
  lon double precision not null,
  phone text,
  address text,
  city text,
  website text,
  opening_hours text,
  delivery boolean,
  updated_at timestamptz not null default now()
);
create index if not exists restaurants_chain_idx on public.restaurants (chain);
create index if not exists restaurants_grp_idx on public.restaurants (grp, sub);
create index if not exists restaurants_latlon_idx on public.restaurants (lat, lon);

alter table public.restaurants enable row level security;
drop policy if exists restaurants_read on public.restaurants;
create policy restaurants_read on public.restaurants for select to anon, authenticated using (true);

-- distance in km (haversine)
create or replace function public.km(lat1 double precision, lon1 double precision, lat2 double precision, lon2 double precision)
returns double precision language sql immutable as $$
  select 6371 * 2 * asin(sqrt(power(sin(radians(lat2 - lat1) / 2), 2) +
         cos(radians(lat1)) * cos(radians(lat2)) * power(sin(radians(lon2 - lon1) / 2), 2)))
$$;

-- chains (with branch count, nearest branch and whether the deal channels posted an offer for them lately)
create or replace function public.restaurant_chains(p_lat double precision default null, p_lon double precision default null,
    p_grp text default null, p_sub text default null, p_q text default null, p_offers boolean default false, p_limit int default 60)
returns table (chain text, chain_name text, grp text, sub text, branches int, nearest_km double precision, phone text, offers int)
language sql stable security invoker set search_path = public as $$
  with r as (
    select x.*, case when p_lat is null then null else public.km(p_lat, p_lon, x.lat, x.lon) end as d
    from public.restaurants x
    where (p_grp is null or x.grp = p_grp) and (p_sub is null or x.sub = p_sub)
      and (p_q is null or x.name ilike '%' || p_q || '%' or x.chain_name ilike '%' || p_q || '%' or coalesce(x.name_en, '') ilike '%' || p_q || '%')
      and (p_lat is null or (abs(x.lat - p_lat) < 0.6 and abs(x.lon - p_lon) < 0.6))   -- ~60 km around the customer
  ), c as (
    select r.chain, min(r.chain_name) as chain_name, mode() within group (order by r.grp) as grp,
           mode() within group (order by r.sub) as sub, count(*)::int as branches, min(r.d) as nearest_km,
           (array_agg(r.phone order by r.d nulls last) filter (where r.phone is not null))[1] as phone
    from r group by r.chain
  )
  select c.chain, c.chain_name, c.grp, c.sub, c.branches, c.nearest_km, c.phone,
         (select count(*)::int from public.tg_posts t where t.posted_at > now() - interval '14 days'
            and length(c.chain_name) >= 3 and t.text ilike '%' || c.chain_name || '%') as offers
  from c
  where not p_offers or exists (select 1 from public.tg_posts t where t.posted_at > now() - interval '14 days'
            and length(c.chain_name) >= 3 and t.text ilike '%' || c.chain_name || '%')
  order by case when p_lat is null then 0 else c.nearest_km end, c.branches desc, c.chain_name
  limit greatest(1, least(p_limit, 200));
$$;

-- branches of one chain, nearest first
create or replace function public.restaurant_branches(p_chain text, p_lat double precision default null, p_lon double precision default null)
returns table (id text, name text, lat double precision, lon double precision, phone text, address text, city text,
               opening_hours text, website text, delivery boolean, km double precision)
language sql stable security invoker set search_path = public as $$
  select x.id, x.name, x.lat, x.lon, x.phone, x.address, x.city, x.opening_hours, x.website, x.delivery,
         case when p_lat is null then null else public.km(p_lat, p_lon, x.lat, x.lon) end
  from public.restaurants x where x.chain = p_chain
  order by 11 nulls last, x.city, x.name limit 300;
$$;

grant execute on function public.km(double precision, double precision, double precision, double precision) to anon, authenticated;
grant execute on function public.restaurant_chains(double precision, double precision, text, text, text, boolean, int) to anon, authenticated;
grant execute on function public.restaurant_branches(text, double precision, double precision) to anon, authenticated;
