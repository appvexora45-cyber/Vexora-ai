create table if not exists public.user_ai_preferences (
  user_id uuid primary key references auth.users(id) on delete cascade,
  department text not null default 'chat' check (department in ('chat','coding')),
  preferred_provider text not null default 'auto' check (preferred_provider in ('auto','google','openai','groq','sambanova','openrouter','cloudflare','cohere','deepseek')),
  updated_at timestamptz not null default now()
);
alter table public.user_ai_preferences enable row level security;
drop policy if exists "Users can read own AI preferences" on public.user_ai_preferences;
create policy "Users can read own AI preferences" on public.user_ai_preferences for select to authenticated using (auth.uid() = user_id);
drop policy if exists "Users can insert own AI preferences" on public.user_ai_preferences;
create policy "Users can insert own AI preferences" on public.user_ai_preferences for insert to authenticated with check (auth.uid() = user_id);
drop policy if exists "Users can update own AI preferences" on public.user_ai_preferences;
create policy "Users can update own AI preferences" on public.user_ai_preferences for update to authenticated using (auth.uid() = user_id) with check (auth.uid() = user_id);
revoke all on public.user_ai_preferences from anon;
grant select,insert,update on public.user_ai_preferences to authenticated;
