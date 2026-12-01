-- Old-discount cleanup in batches (one big update deadlocked with the scanner).
drop function if exists public.expire_old_discounts();
create or replace function public.expire_old_discounts(p_limit int default 3000) returns integer language sql as $$
  -- small batches, skipping rows the scanner is writing right now (a single big update deadlocked with it)
  with pick as (
    select id from public.deals
    where active and deal_since < now() - case when store_id = 'townteam' then interval '2 days' else interval '5 days' end
    order by deal_since limit p_limit for update skip locked),
  x as (update public.deals d set active = false, stale_price = d.current_price, updated_at = now() from pick where d.id = pick.id returning 1)
  select count(*)::int from x;
$$;
revoke all on function public.expire_old_discounts(int) from public, anon, authenticated;
grant execute on function public.expire_old_discounts(int) to service_role;
