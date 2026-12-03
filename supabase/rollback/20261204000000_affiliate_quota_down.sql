drop function if exists public.usage_snapshot();
delete from public.app_config where key = 'affiliate';
