-- Wording: the 50% advance payment is called "ديبوزت" (deposit) in the app and messages.
update public.app_config set value = to_jsonb(replace(replace(value #>> '{}', 'العربون', 'الديبوزت'), 'عربون', 'ديبوزت'))
where key = 'deposit_info' and jsonb_typeof(value) = 'string';
