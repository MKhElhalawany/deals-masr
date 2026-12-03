-- Offers restaurants list themselves on Google (Google Shopping product ads), besides the ones read on their sites.
alter table public.restaurant_offers add column if not exists via text not null default 'site';   -- site | google
