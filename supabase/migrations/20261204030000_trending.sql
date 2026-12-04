-- «الناس بتدوّر على»: what customers search, counted (no user ids kept), for trending chips in the search screen.
create table if not exists public.search_counts (
  q text not null,
  day date not null default current_date,
  n int not null default 1,
  primary key (q, day)
);
alter table public.search_counts enable row level security;
revoke all on public.search_counts from anon, authenticated;
create or replace function public.count_search(p_q text) returns void language sql security definer set search_path = public as $$
  insert into public.search_counts (q, day, n) values (lower(left(trim(p_q), 40)), current_date, 1)
  on conflict (q, day) do update set n = public.search_counts.n + 1;
$$;
revoke all on function public.count_search(text) from public, anon, authenticated;
grant execute on function public.count_search(text) to service_role;
create or replace function public.trending_searches(p_limit int default 10) returns table (q text, n bigint)
language sql stable security definer set search_path = public as $$
  select q, sum(n) from public.search_counts where day >= current_date - 2 and length(q) >= 3
  group by q having sum(n) >= 2 order by 2 desc limit greatest(1, least(p_limit, 20));
$$;
revoke all on function public.trending_searches(int) from public;
grant execute on function public.trending_searches(int) to anon, authenticated;
