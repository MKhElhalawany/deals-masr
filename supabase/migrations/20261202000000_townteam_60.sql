-- Town Team: most of its "discounts" are inflated; show only deals of 60% or more (owner's rule, 2026-12-01).
create or replace function public.townteam_min_pct() returns trigger language plpgsql as $$
begin
  -- deal_pct is a generated column (not filled yet in a BEFORE trigger) → same formula here
  if new.store_id = 'townteam' and coalesce(round((new.original_price - new.current_price) / nullif(new.original_price, 0) * 100, 1),
                                            new.min_discount_pct, 0) < 60 then
    new.active := false;
  end if;
  return new;
end $$;

drop trigger if exists townteam_min_pct on public.deals;
create trigger townteam_min_pct before insert or update on public.deals
  for each row execute function public.townteam_min_pct();

update public.deals set active = false where store_id = 'townteam' and active and coalesce(deal_pct, 0) < 60;
