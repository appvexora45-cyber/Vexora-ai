-- Per-user AI department/provider preference. Provider credentials are never stored here.
create table if not exists public.user_ai_preferences (
  user_id uuid primary key references auth.users(id) on delete cascade,
  department text not null default 'chat' check (department in ('chat', 'coding')),
  preferred_provider text not null default 'auto' check (preferred_provider in (
    'auto', 'google', 'openai', 'groq', 'sambanova', 'openrouter', 'cloudflare', 'cohere', 'deepseek'
  )),
  updated_at timestamptz not null default now()
);

alter table public.user_ai_preferences enable row level security;
revoke all on table public.user_ai_preferences from anon;
grant select, insert, update on table public.user_ai_preferences to authenticated;

drop policy if exists user_ai_preferences_select_own on public.user_ai_preferences;
create policy user_ai_preferences_select_own
  on public.user_ai_preferences for select to authenticated
  using (auth.uid() = user_id);

drop policy if exists user_ai_preferences_insert_own on public.user_ai_preferences;
create policy user_ai_preferences_insert_own
  on public.user_ai_preferences for insert to authenticated
  with check (auth.uid() = user_id);

drop policy if exists user_ai_preferences_update_own on public.user_ai_preferences;
create policy user_ai_preferences_update_own
  on public.user_ai_preferences for update to authenticated
  using (auth.uid() = user_id)
  with check (auth.uid() = user_id);

comment on table public.user_ai_preferences is
  'User-selected VEXORA AI department and provider. Contains no API keys or provider secrets.';