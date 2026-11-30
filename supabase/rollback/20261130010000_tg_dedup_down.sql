drop trigger if exists tg_posts_dedup_trg on public.tg_posts;
drop function if exists public.tg_posts_before_insert();
drop index if exists public.tg_posts_dedup;
alter table public.tg_posts drop column if exists dedup_key;
drop function if exists public.tg_dedup_key(text, text);
