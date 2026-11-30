-- 50% deposit before a SHEIN order is confirmed: the customer uploads the transfer screenshot from the app, the server
-- sends it to the owner's WhatsApp with confirm / reject links. Additive.
alter table public.orders add column if not exists phone2 text check (phone2 is null or phone2 ~ '^\+?[0-9]{8,15}$');
alter table public.orders add column if not exists deposit_path text;
alter table public.orders add column if not exists deposit_egp numeric(12,2);
alter table public.orders add column if not exists owner_notified boolean not null default false;

insert into public.app_config (key, value)
values ('deposit_info', '"حوّل العربون على فودافون كاش أو إنستاباي على رقم 01050038728، وصوّر التحويل وارفعه هنا."'::jsonb)
on conflict (key) do nothing;

-- private bucket for the transfer screenshots (only the server reads them; the owner gets a time-limited link)
do $$ begin
  if exists (select 1 from information_schema.schemata where schema_name = 'storage') then
    insert into storage.buckets (id, name, public) values ('deposits', 'deposits', false) on conflict (id) do nothing;
  end if;
end $$;
