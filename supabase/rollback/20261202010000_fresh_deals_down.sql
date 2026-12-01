drop trigger if exists deal_freshness on public.deals;
drop function if exists public.deal_freshness();
drop function if exists public.expire_stale_deals();
alter table public.deals drop column if exists stale_price;
