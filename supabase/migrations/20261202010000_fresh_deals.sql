-- The app cleans itself: a discount is shown for a limited time from when its price dropped
-- (Town Team 2 days — its "80%" is often permanent; other stores 5 days). After that it is hidden and comes back
-- ONLY if the price drops below the price it was hidden at (owner's rule, 2026-12-02).
alter table public.deals add column if not exists stale_price numeric(12,2);

create or replace function public.deal_freshness() returns trigger language plpgsql as $$
declare pct numeric;
begin
  pct := coalesce(round((new.original_price - new.current_price) / nullif(new.original_price, 0) * 100, 1), new.min_discount_pct, 0);
  if tg_op = 'UPDATE' then
    -- hidden as stale: stays hidden unless the price is lower than when it was hidden
    if new.active and not old.active and old.stale_price is not null then
      if new.current_price < old.stale_price * 0.99 then new.stale_price := null; new.deal_since := now();
      else new.active := false; new.deal_since := old.deal_since; end if;
    end if;
    -- a further real drop while showing counts as a new deal
    if new.active and old.active and new.current_price < old.current_price * 0.97 then new.deal_since := now(); end if;
  end if;
  if new.store_id = 'townteam' and pct < 30 then new.active := false; end if;
  return new;
end $$;

drop trigger if exists townteam_min_pct on public.deals;
drop function if exists public.townteam_min_pct();
drop trigger if exists deal_freshness on public.deals;
create trigger deal_freshness before insert or update on public.deals for each row execute function public.deal_freshness();

-- Hides deals whose price has not moved for too long (run every hour by the scheduler). */
create or replace function public.expire_stale_deals() returns integer language sql as $$
  with x as (
    update public.deals set active = false, stale_price = current_price, updated_at = now()
    where active and deal_since < now() - case when store_id = 'townteam' then interval '2 days' else interval '5 days' end
    returning 1)
  select count(*)::int from x;
$$;
