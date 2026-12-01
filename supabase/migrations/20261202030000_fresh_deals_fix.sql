-- The hourly "old discount" cleanup clashed by name with the existing expire_stale_deals(p_hours) (deals no longer
-- listed by the store) → the job failed. Own name for it.
drop function if exists public.expire_stale_deals();

create or replace function public.expire_old_discounts() returns integer language sql as $$
  with x as (
    update public.deals set active = false, stale_price = current_price, updated_at = now()
    where active and deal_since < now() - case when store_id = 'townteam' then interval '2 days' else interval '5 days' end
    returning 1)
  select count(*)::int from x;
$$;
revoke all on function public.expire_old_discounts() from public, anon, authenticated;
grant execute on function public.expire_old_discounts() to service_role;
