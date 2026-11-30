alter table public.orders drop column if exists phone2, drop column if exists deposit_path,
  drop column if exists deposit_egp, drop column if exists owner_notified;
delete from public.app_config where key = 'deposit_info';
