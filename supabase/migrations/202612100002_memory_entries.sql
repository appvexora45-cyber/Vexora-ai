create table if not exists public.memory_entries (
    id uuid primary key,
    user_id uuid not null references auth.users(id) on delete cascade,
    content text not null check (char_length(content) between 1 and 8000),
    category text not null default 'conversation'
        check (category in ('conversation', 'profile', 'explicit')),
    created_at timestamptz not null,
    updated_at timestamptz not null,
    deleted_at timestamptz null
);
create index if not exists memory_entries_user_updated_idx
    on public.memory_entries (user_id, updated_at desc);
alter table public.memory_entries enable row level security;
drop policy if exists "Users can read own memories" on public.memory_entries;
create policy "Users can read own memories" on public.memory_entries
    for select to authenticated using ((select auth.uid()) = user_id);
drop policy if exists "Users can insert own memories" on public.memory_entries;
create policy "Users can insert own memories" on public.memory_entries
    for insert to authenticated with check ((select auth.uid()) = user_id);
drop policy if exists "Users can update own memories" on public.memory_entries;
create policy "Users can update own memories" on public.memory_entries
    for update to authenticated using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);
drop policy if exists "Users can delete own memories" on public.memory_entries;
create policy "Users can delete own memories" on public.memory_entries
    for delete to authenticated using ((select auth.uid()) = user_id);
grant select, insert, update, delete on public.memory_entries to authenticated;
