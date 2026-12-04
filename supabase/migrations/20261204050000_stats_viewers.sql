-- 📊 people allowed to see the app statistics only (no order management, no settings)
create table if not exists app_private.stats_viewers (email text primary key check (email = lower(email)));
insert into app_private.stats_viewers(email) values ('ahmed.saeedelfeky20@gmail.com') on conflict do nothing;

create or replace function public.can_view_stats() returns boolean language plpgsql stable security definer set search_path = public, auth as $$
declare ok boolean;
begin
  if public.is_admin() then return true; end if;
  -- only a confirmed e-mail counts, so nobody can claim the address by signing up with it unverified
  select exists (select 1 from auth.users u join app_private.stats_viewers v on v.email = lower(u.email)
                 where u.id = auth.uid() and u.email_confirmed_at is not null) into ok;
  return coalesce(ok, false);
end $$;
revoke all on function public.can_view_stats() from public, anon;
grant execute on function public.can_view_stats() to authenticated;

create or replace function public.admin_stats() returns jsonb language plpgsql stable security definer set search_path = public, auth as $$
begin
  if not public.can_view_stats() then raise exception 'admin only'; end if;
  return jsonb_build_object(
    'users_total', (select count(*) from auth.users),
    'users_today', (select count(*) from auth.users where created_at >= current_date),
    'users_7d', (select count(*) from auth.users where created_at >= now() - interval '7 days'),
    'active_today', (select count(*) from auth.users where last_sign_in_at >= current_date),
    'active_7d', (select count(*) from auth.users where last_sign_in_at >= now() - interval '7 days'),
    'orders_by_status', coalesce((select jsonb_object_agg(status, n) from (select status, count(*) n from public.orders group by status) x), '{}'),
    'orders_7d', (select count(*) from public.orders where created_at >= now() - interval '7 days'),
    'sales_30d_egp', (select coalesce(sum(total_egp), 0) from public.orders where status <> 'cancelled' and created_at >= now() - interval '30 days'),
    'deals_active', (select count(*) from public.deals where active),
    'deals_new_24h', (select count(*) from public.deals where active and deal_since >= now() - interval '24 hours'),
    'shares_pending', (select count(*) from public.deal_submissions where status = 'pending'),
    'reactions_7d', (select count(*) from public.deal_votes where created_at >= now() - interval '7 days'),
    'top_searches', coalesce((select jsonb_agg(jsonb_build_object('q', q, 'n', n)) from (select q, sum(n) n from public.search_counts
        where day >= current_date - 6 group by q order by 2 desc limit 10) s), '[]'),
    'top_deals', coalesce((select jsonb_agg(jsonb_build_object('id', o.deal_id, 'title', left(d.title, 70), 'n', o.n)) from (
        select deal_id, sum(n) n from public.deal_opens where day >= current_date - 6 group by deal_id order by 2 desc limit 10) o
        left join public.deals d on d.id::text = o.deal_id), '[]')
  );
end $$;
