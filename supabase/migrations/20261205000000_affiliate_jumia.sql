-- Jumia JForce referral: the owner's consultant label (public — it is inside every JForce tracking link anyone opens)
update public.app_config set value = coalesce(value, '{}'::jsonb) || jsonb_build_object('jumia.com.eg',
  jsonb_build_object('casid', '32ca44b0-8633-4c43-8468-ccd0bda2e0ba', 'adjust_t', '1hao9f64_1heefw7z'))
where key = 'affiliate';
insert into public.app_config (key, value) select 'affiliate', jsonb_build_object('jumia.com.eg',
  jsonb_build_object('casid', '32ca44b0-8633-4c43-8468-ccd0bda2e0ba', 'adjust_t', '1hao9f64_1heefw7z'))
where not exists (select 1 from public.app_config where key = 'affiliate');
