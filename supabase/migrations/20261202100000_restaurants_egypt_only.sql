-- The Sinai / western import tiles were rectangles and also caught places in Israel, Gaza, Aqaba and Libya: remove them.
delete from public.restaurants
where lon > 34.92 or lon < 24.95 or lat > 31.7 or lat < 21.99
   or (lat > 29.45 and lon > 34.90 + (lat - 29.49) * (34.22 - 34.90) / (31.32 - 29.49))
   or name ~ '[֐-׿]' or coalesce(address, '') ~ '[֐-׿]'
   or regexp_replace(coalesce(phone, ''), '[\s-]', '', 'g') ~ '^\+?(972|970|962)';
-- generic names («Cafe», «مطعم») were grouped into one fake chain: each such place stands alone
update public.restaurants set chain = id where chain = 'x' or length(chain) < 3;
