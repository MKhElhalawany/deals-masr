-- Speed for many users: text search on titles / channel posts (ilike '%word%') and the sort orders the app uses.
-- pg_trgm lets ilike use an index instead of reading every row.
do $$ begin
  create extension if not exists pg_trgm with schema extensions;
exception when others then
  begin create extension if not exists pg_trgm; exception when others then raise notice 'pg_trgm not available: %', sqlerrm; end;
end $$;

do $$ declare sch text; begin
  select n.nspname into sch from pg_opclass o join pg_namespace n on n.oid = o.opcnamespace where o.opcname = 'gin_trgm_ops' limit 1;
  if sch is not null then
    execute format('create index if not exists deals_title_trgm on public.deals using gin (title %I.gin_trgm_ops)', sch);
    execute format('create index if not exists tg_posts_text_trgm on public.tg_posts using gin (text %I.gin_trgm_ops)', sch);
  end if;
end $$;

create index if not exists deals_active_since on public.deals (deal_since desc) where active;
create index if not exists deals_cat_pct on public.deals (category, deal_pct desc) where active;
