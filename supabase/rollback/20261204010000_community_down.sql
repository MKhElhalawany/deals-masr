drop function if exists public.deal_heat(text);
drop table if exists public.deal_votes;
drop trigger if exists sub_notify on public.deal_submissions;
drop trigger if exists sub_limit on public.deal_submissions;
drop function if exists app_private.sub_notify();
drop function if exists app_private.sub_limit();
drop table if exists public.deal_submissions;
