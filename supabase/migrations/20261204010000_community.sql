-- Community: customers share deals they found (the owner approves them on Telegram) and vote 🔥 on deals.
create table if not exists public.deal_submissions (
  id bigint generated always as identity primary key,
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  url text not null check (url ~* '^https?://' and length(url) <= 600),
  note text check (length(note) <= 400),
  price numeric(12,2) check (price is null or price > 0),
  status text not null default 'pending' check (status in ('pending', 'approved', 'rejected')),
  created_at timestamptz not null default now()
);
alter table public.deal_submissions enable row level security;
drop policy if exists sub_insert on public.deal_submissions;
create policy sub_insert on public.deal_submissions for insert to authenticated
  with check (user_id = auth.uid() and status = 'pending');
drop policy if exists sub_own on public.deal_submissions;
create policy sub_own on public.deal_submissions for select to authenticated using (user_id = auth.uid());
-- at most 10 shares a day per customer
create or replace function app_private.sub_limit() returns trigger language plpgsql security definer set search_path = public as $$
begin
  if (select count(*) from public.deal_submissions where user_id = new.user_id and created_at > now() - interval '1 day') >= 10 then
    raise exception 'وصلت للحد اليومي (10 عروض) — شكراً ليك!';
  end if;
  return new;
end $$;
drop trigger if exists sub_limit on public.deal_submissions;
create trigger sub_limit before insert on public.deal_submissions for each row execute function app_private.sub_limit();
-- tell the owner (Telegram, with approve / reject buttons)
create or replace function app_private.sub_notify() returns trigger language plpgsql security definer set search_path = public as $$
begin
  perform app_private.call_scan(jsonb_build_object('job', 'submission', 'id', new.id));
  return new;
exception when others then return new;
end $$;
drop trigger if exists sub_notify on public.deal_submissions;
create trigger sub_notify after insert on public.deal_submissions for each row execute function app_private.sub_notify();

-- 🔥 votes: one per customer per deal
create table if not exists public.deal_votes (
  deal_id text not null,
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (deal_id, user_id)
);
alter table public.deal_votes enable row level security;
drop policy if exists votes_own on public.deal_votes;
create policy votes_own on public.deal_votes for all to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
create or replace function public.deal_heat(p_deal text) returns jsonb language sql stable security definer set search_path = public as $$
  select jsonb_build_object('votes', (select count(*) from public.deal_votes where deal_id = p_deal),
                            'mine', exists (select 1 from public.deal_votes where deal_id = p_deal and user_id = auth.uid()))
$$;
revoke all on function public.deal_heat(text) from public, anon;
grant execute on function public.deal_heat(text) to authenticated;
