-- "عروض مطرقعة": the same deal is often posted again (or by several channels) → keep one copy.
alter table public.tg_posts add column if not exists dedup_key text;

create or replace function public.tg_dedup_key(p_text text, p_url text) returns text
language sql immutable as $$
  select md5(coalesce(nullif(regexp_replace(lower(coalesce(p_url, '')), '[?#].*$', ''), ''),
                      left(regexp_replace(lower(coalesce(p_text, '')), '[^[:alnum:]]+', '', 'g'), 160)))
$$;

update public.tg_posts set dedup_key = public.tg_dedup_key(text, url) where dedup_key is null;
-- keep the newest copy of each deal
delete from public.tg_posts t using public.tg_posts n
where t.dedup_key = n.dedup_key and (t.posted_at, t.post_id) < (n.posted_at, n.post_id);
create unique index if not exists tg_posts_dedup on public.tg_posts (dedup_key);

create or replace function public.tg_posts_before_insert() returns trigger
language plpgsql as $$
begin
  new.dedup_key := public.tg_dedup_key(new.text, new.url);
  if exists (select 1 from public.tg_posts p where p.dedup_key = new.dedup_key
             and not (p.channel = new.channel and p.post_id = new.post_id)) then
    -- the same deal again: refresh the time of the existing copy so it moves up, don't add a duplicate
    update public.tg_posts set posted_at = greatest(posted_at, new.posted_at) where dedup_key = new.dedup_key;
    return null;
  end if;
  return new;
end $$;
drop trigger if exists tg_posts_dedup_trg on public.tg_posts;
create trigger tg_posts_dedup_trg before insert on public.tg_posts for each row execute function public.tg_posts_before_insert();
