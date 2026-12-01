-- People who started the public "عروض مصر" Telegram bot (daily best deals). Server-only table.
create table if not exists public.tg_subscribers (
  chat_id    bigint primary key,
  name       text,
  active     boolean not null default true,
  created_at timestamptz not null default now()
);
alter table public.tg_subscribers enable row level security;   -- no policies: only the server (service role) reads / writes
revoke all on public.tg_subscribers from anon, authenticated;
