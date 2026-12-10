create table if not exists public.vexora_media_jobs (
  interaction_id text primary key,
  user_id uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now()
);
create index if not exists vexora_media_jobs_user_created_idx
  on public.vexora_media_jobs (user_id, created_at desc);
alter table public.vexora_media_jobs enable row level security;
revoke all on public.vexora_media_jobs from anon, authenticated;
