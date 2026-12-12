create table if not exists public.ai_provider_usage (
  id bigint generated always as identity primary key,
  user_id uuid references auth.users(id) on delete set null,
  provider_id text not null,
  department text not null check (department in ('chat','coding','image','video','voice')),
  model text,
  outcome text not null check (outcome in ('success','failed')),
  latency_ms integer check (latency_ms is null or latency_ms >= 0),
  request_id uuid not null,
  created_at timestamptz not null default now()
);
create index if not exists ai_provider_usage_created_at_idx on public.ai_provider_usage (created_at desc);
create index if not exists ai_provider_usage_provider_created_idx on public.ai_provider_usage (provider_id, created_at desc);
create index if not exists ai_provider_usage_user_created_idx on public.ai_provider_usage (user_id, created_at desc);
alter table public.ai_provider_usage enable row level security;
revoke all on public.ai_provider_usage from anon, authenticated;
grant all on public.ai_provider_usage to service_role;

create table if not exists public.ai_provider_controls (
  provider_id text primary key check (provider_id in ('google','openai','groq','sambanova','openrouter','cloudflare','cohere','deepseek','pollinations','agnes','fish_audio')),
  enabled boolean not null default true,
  auto_enabled boolean not null default false,
  priority integer not null default 50 check (priority between 1 and 100),
  daily_request_limit integer check (daily_request_limit is null or daily_request_limit between 1 and 100000),
  updated_by uuid references auth.users(id) on delete set null,
  updated_at timestamptz not null default now()
);
alter table public.ai_provider_controls enable row level security;
revoke all on public.ai_provider_controls from anon, authenticated;
grant all on public.ai_provider_controls to service_role;

comment on table public.ai_provider_usage is 'Server-side AI provider usage events. No prompts or provider credentials are stored.';
comment on table public.ai_provider_controls is 'Admin-only provider enablement, routing priority and daily request caps.';

create or replace function public.ai_provider_usage_counts_since(p_since timestamptz)
returns table(provider_id text, request_count bigint)
language sql
stable
security invoker
set search_path = ''
as $$
  select usage.provider_id, count(*)::bigint
  from public.ai_provider_usage as usage
  where usage.created_at >= p_since and usage.outcome = 'success'
  group by usage.provider_id;
$$;
revoke all on function public.ai_provider_usage_counts_since(timestamptz) from public, anon, authenticated;
grant execute on function public.ai_provider_usage_counts_since(timestamptz) to service_role;
