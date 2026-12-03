-- Votes become reactions: 🔥 fire · ❤️ love · 😮 wow · 🌹 rose (one per customer per deal, can be changed).
alter table public.deal_votes add column if not exists reaction text not null default 'fire'
  check (reaction in ('fire', 'love', 'wow', 'rose'));
create or replace function public.deal_heat(p_deal text) returns jsonb language sql stable security definer set search_path = public as $$
  select jsonb_build_object(
    'votes', (select count(*) from public.deal_votes where deal_id = p_deal),
    'by', coalesce((select jsonb_object_agg(reaction, n) from (select reaction, count(*) n from public.deal_votes
                     where deal_id = p_deal group by reaction) x), '{}'::jsonb),
    'mine', (select reaction from public.deal_votes where deal_id = p_deal and user_id = auth.uid()))
$$;
revoke all on function public.deal_heat(text) from public, anon;
grant execute on function public.deal_heat(text) to authenticated;
