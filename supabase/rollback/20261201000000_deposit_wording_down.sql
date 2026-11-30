update public.app_config set value = to_jsonb(replace(replace(value #>> '{}', 'الديبوزت', 'العربون'), 'ديبوزت', 'عربون'))
where key = 'deposit_info' and jsonb_typeof(value) = 'string';
