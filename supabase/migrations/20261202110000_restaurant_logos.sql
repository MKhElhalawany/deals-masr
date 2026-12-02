-- Restaurant logos: from the brand's Wikidata entry (OSM brand:wikidata), the brand's website icon, or Google's
-- knowledge panel picture (saved the first time someone opens the restaurant).
alter table public.restaurants add column if not exists brand_wikidata text;
alter table public.restaurants add column if not exists logo text;
create index if not exists restaurants_logo_todo_idx on public.restaurants (brand_wikidata) where logo is null and brand_wikidata is not null;

drop function if exists public.restaurant_chains(double precision, double precision, text, text, text, boolean, int);
create or replace function public.restaurant_chains(p_lat double precision default null, p_lon double precision default null,
    p_grp text default null, p_sub text default null, p_q text default null, p_offers boolean default false, p_limit int default 60)
returns table (chain text, chain_name text, grp text, sub text, branches int, nearest_km double precision, phone text, offers int, logo text)
language sql stable security invoker set search_path = public as $$
  with r as (
    select x.*, case when p_lat is null then null else public.km(p_lat, p_lon, x.lat, x.lon) end as d
    from public.restaurants x
    where (p_grp is null or x.grp = p_grp) and (p_sub is null or x.sub = p_sub)
      and (p_q is null or x.name ilike '%' || p_q || '%' or x.chain_name ilike '%' || p_q || '%' or coalesce(x.name_en, '') ilike '%' || p_q || '%')
      and (p_lat is null or (abs(x.lat - p_lat) < 0.6 and abs(x.lon - p_lon) < 0.6))
  ), c as (
    select r.chain, min(r.chain_name) as chain_name, mode() within group (order by r.grp) as grp,
           mode() within group (order by r.sub) as sub, count(*)::int as branches, min(r.d) as nearest_km,
           (array_agg(r.phone order by r.d nulls last) filter (where r.phone is not null))[1] as phone,
           coalesce(max(nullif(r.logo, 'none')), (array_agg('https://www.google.com/s2/favicons?sz=128&domain=' ||
              regexp_replace(r.website, '^https?://(www\.)?([^/]+).*$', '\2')) filter (where r.website ~ '^https?://'))[1]) as logo
    from r group by r.chain
  )
  select c.chain, c.chain_name, c.grp, c.sub, c.branches, c.nearest_km, c.phone,
         (select count(*)::int from public.tg_posts t where t.posted_at > now() - interval '14 days'
            and length(c.chain_name) >= 3 and t.text ilike '%' || c.chain_name || '%') as offers, c.logo
  from c
  where not p_offers or exists (select 1 from public.tg_posts t where t.posted_at > now() - interval '14 days'
            and length(c.chain_name) >= 3 and t.text ilike '%' || c.chain_name || '%')
  order by case when p_lat is null then 0 else c.nearest_km end, c.branches desc, c.chain_name
  limit greatest(1, least(p_limit, 200));
$$;
grant execute on function public.restaurant_chains(double precision, double precision, text, text, text, boolean, int) to anon, authenticated;
