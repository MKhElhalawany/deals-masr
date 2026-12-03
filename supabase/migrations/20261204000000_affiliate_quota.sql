-- Store referral (affiliate) settings, per store domain; empty until the owner joins a programme.
insert into public.app_config (key, value) values ('affiliate', '{}'::jsonb) on conflict (key) do nothing;

-- Daily usage numbers vs the free plan, for the owner's Telegram alert (server-only).
create or replace function public.usage_snapshot()
returns jsonb language plpgsql security definer set search_path = public, auth as $$
begin
  return jsonb_build_object(
    'db_mb', round(pg_database_size(current_database()) / 1048576.0),
    'users_30d', (select count(*) from auth.users where last_sign_in_at > now() - interval '30 days'),
    'users_total', (select count(*) from auth.users),
    'deals', (select count(*) from public.deals)
  );
end $$;
revoke all on function public.usage_snapshot() from public, anon, authenticated;
grant execute on function public.usage_snapshot() to service_role;
