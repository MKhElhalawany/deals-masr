-- The scanner knows some categories for sure (Town Team: the collection / sizes say "kids") — set them even when the
-- deal already has a guessed category (ingest keeps the old one).
create or replace function public.force_category(p_ids text[], p_cat text) returns int
language sql security definer set search_path = public as $$
  with x as (update public.deals set category = p_cat, updated_at = now()
             where id = any(p_ids) and category is distinct from p_cat returning 1)
  select count(*)::int from x;
$$;
revoke all on function public.force_category(text[], text) from public, anon, authenticated;
grant execute on function public.force_category(text[], text) to service_role;
