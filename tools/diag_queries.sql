-- read-only diagnostics printed by CI (edge job). One query per line.
select store, status, count(*), max(at) from public.phone_reports group by 1,2 order by 1,2;
select store, ok, message, last_run from public.scraper_status order by store;
select store_id, active, count(*) from public.deals group by 1,2 order by 1,2;
select id, title, current_price, original_price, deal_pct from public.deals where active and title ilike '%tooth%' order by deal_pct desc limit 8;
select store_id, count(*) filter (where deal_pct >= 70) as mega, count(*) filter (where deal_pct >= 70 and original_price >= current_price * 8) as x8 from public.deals where active group by 1;
select status, count(*), sum(items) as items, sum(saved) as saved, max(note) as note from public.phone_reports where at > now() - interval '3 days' group by 1;
select count(*) as posts, count(price) as with_price, min(post_id), max(post_id), max(posted_at) from public.tg_posts;
select audit_status, count(*) from public.deals where active or audit_status = 'fake' group by 1;
select category, count(*) from public.deals where active group by 1 order by 2 desc limit 40;
select left(title, 60) as t, current_price as p, original_price as o, typical_low as lo, typical_high as hi, audit_note from public.deals where audit_status = 'fake' order by audited_at desc limit 25;
select left(title, 50) as t, current_price as p, original_price as o, typical_high as hi, category from public.deals where audit_status = 'ok' order by audited_at desc limit 12;
select kind, left(message, 160) as msg, url, count(*), max(at) from public.client_logs where at > now() - interval '2 days' group by 1,2,3 order by 5 desc limit 40;
select left(message, 600), at from public.client_logs where message like 'Access to fetch%cmc%' order by at desc limit 2;
select kind, message, at from public.client_logs where kind in ('file_prompt','file_answer','file_confirm','app_crash','engine_start_fail','engine_timeout','engine','engine_fail','engine_ext','auto_reload','cmc_proxy','cmc_proxy_err','empty_list','webview','permission','camera_denied','renderer_gone','load_error') order by at desc limit 10;
select kind, left(message,300), at from public.client_logs where kind in ('blocked_nav') order by at desc limit 10;
select j.jobname, d.status, left(d.return_message, 200) as msg, d.start_time from cron.job_run_details d join cron.job j using (jobid) where j.jobname = 'expire-old-discounts' order by d.start_time desc limit 3;
select store_id, count(*) filter (where active) as active, count(*) filter (where active and deal_since < now() - interval '5 days') as old5, count(*) filter (where stale_price is not null) as stale from public.deals group by 1;
select store_id, category, left(title,60) as t, right(url,70) as u from public.deals where active and store_id='townteam' order by random() limit 12;
