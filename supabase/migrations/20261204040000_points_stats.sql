-- ───── Points («نقاط لُقطة»): earned by sharing deals that get published and by inviting friends;
-- spent on SHEIN orders (10 points = 1 EGP off the amount paid on delivery).
create table if not exists public.points_ledger (
  id bigint generated always as identity primary key,
  user_id uuid not null references auth.users (id) on delete cascade,
  delta int not null,
  reason text not null check (reason in ('share', 'invite', 'invited', 'order', 'refund', 'bonus')),
  ref text not null default '',
  created_at timestamptz not null default now(),
  unique (user_id, reason, ref)
);
alter table public.points_ledger enable row level security;
drop policy if exists points_own on public.points_ledger;
create policy points_own on public.points_ledger for select to authenticated using (user_id = auth.uid());

create or replace function public.my_points() returns int language sql stable security definer set search_path = public as $$
  select coalesce(sum(delta), 0)::int from public.points_ledger where user_id = auth.uid()
$$;
grant execute on function public.my_points() to authenticated;

-- invite codes
create table if not exists public.invites (
  user_id uuid primary key references auth.users (id) on delete cascade,
  code text not null unique,
  invited_by uuid references auth.users (id) on delete set null,
  created_at timestamptz not null default now()
);
alter table public.invites enable row level security;
create or replace function public.my_invite_code() returns text language plpgsql security definer set search_path = public as $$
declare c text;
begin
  if auth.uid() is null then return null; end if;
  select code into c from public.invites where user_id = auth.uid();
  if c is null then
    c := upper(substr(md5(auth.uid()::text || 'lo2ta'), 1, 6));
    insert into public.invites (user_id, code) values (auth.uid(), c) on conflict (user_id) do nothing;
    select code into c from public.invites where user_id = auth.uid();
  end if;
  return c;
end $$;
grant execute on function public.my_invite_code() to authenticated;
-- a new customer (account under 7 days old) enters a friend's code once: both get 50 points
create or replace function public.use_invite(p_code text) returns text language plpgsql security definer set search_path = public, auth as $$
declare inviter uuid; me uuid := auth.uid(); joined timestamptz;
begin
  if me is null then return 'سجّل دخول الأول'; end if;
  perform public.my_invite_code();
  select user_id into inviter from public.invites where code = upper(trim(p_code));
  if inviter is null then return 'الكود ده مش صحيح'; end if;
  if inviter = me then return 'مينفعش تستخدم كودك'; end if;
  if (select invited_by from public.invites where user_id = me) is not null then return 'استخدمت كود قبل كده'; end if;
  select created_at into joined from auth.users where id = me;
  if joined < now() - interval '7 days' then return 'الكود للحسابات الجديدة بس'; end if;
  update public.invites set invited_by = inviter where user_id = me;
  insert into public.points_ledger (user_id, delta, reason, ref) values (me, 50, 'invited', inviter::text) on conflict do nothing;
  insert into public.points_ledger (user_id, delta, reason, ref) values (inviter, 50, 'invite', me::text) on conflict do nothing;
  return 'ok';
end $$;
grant execute on function public.use_invite(text) to authenticated;

-- spending points on a SHEIN order: checked and taken on the server when the order is placed
alter table public.orders add column if not exists points_used int not null default 0 check (points_used >= 0 and points_used <= 5000);
create or replace function app_private.order_points() returns trigger language plpgsql security definer set search_path = public as $$
declare bal int;
begin
  if new.points_used > 0 then
    select coalesce(sum(delta), 0) into bal from public.points_ledger where user_id = new.user_id;
    if bal < new.points_used then new.points_used := greatest(bal, 0); end if;
    if new.points_used > 0 then
      insert into public.points_ledger (user_id, delta, reason, ref) values (new.user_id, -new.points_used, 'order', new.id);
    end if;
  end if;
  return new;
end $$;
drop trigger if exists order_points on public.orders;
create trigger order_points before insert on public.orders for each row execute function app_private.order_points();
-- a cancelled order gives its points back
create or replace function app_private.order_points_refund() returns trigger language plpgsql security definer set search_path = public as $$
begin
  if new.status = 'cancelled' and old.status <> 'cancelled' and new.points_used > 0 then
    insert into public.points_ledger (user_id, delta, reason, ref) values (new.user_id, new.points_used, 'refund', new.id) on conflict do nothing;
  end if;
  return new;
end $$;
drop trigger if exists order_points_refund on public.orders;
create trigger order_points_refund after update on public.orders for each row execute function app_private.order_points_refund();

-- ───── deal opens (for the owner's stats): counted per deal per day, no user ids
create table if not exists public.deal_opens (deal_id text not null, day date not null default current_date, n int not null default 1,
  primary key (deal_id, day));
alter table public.deal_opens enable row level security;
create or replace function public.count_open(p_deal text) returns void language sql security definer set search_path = public as $$
  insert into public.deal_opens (deal_id, day, n) values (left(p_deal, 80), current_date, 1)
  on conflict (deal_id, day) do update set n = public.deal_opens.n + 1;
$$;
grant execute on function public.count_open(text) to authenticated;

-- ───── the owner's dashboard numbers (admin only)
create or replace function public.admin_stats() returns jsonb language plpgsql stable security definer set search_path = public, auth as $$
begin
  if not public.is_admin() then raise exception 'admin only'; end if;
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
revoke all on function public.admin_stats() from public, anon;
grant execute on function public.admin_stats() to authenticated;
