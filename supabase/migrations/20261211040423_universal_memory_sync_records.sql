create table if not exists public.universal_memory_records (
  user_id uuid not null references auth.users(id) on delete cascade,
  id text not null check (char_length(id) between 1 and 120),
  record jsonb not null check (jsonb_typeof(record) = 'object'),
  updated_at timestamptz not null,
  created_at timestamptz not null default now(),
  deleted_at timestamptz,
  primary key (user_id, id),
  constraint universal_memory_record_shape check (
    record ? 'id'
    and record->>'id' = id
    and record ? 'kind'
    and record->>'kind' in ('note', 'message', 'preference')
    and record ? 'updatedAt'
    and jsonb_typeof(record->'updatedAt') = 'number'
  )
);

create index if not exists universal_memory_records_user_updated_idx
  on public.universal_memory_records (user_id, updated_at desc);

alter table public.universal_memory_records enable row level security;

create policy "Users read own universal memory"
  on public.universal_memory_records for select to authenticated
  using ((select auth.uid()) = user_id);

create policy "Users insert own universal memory"
  on public.universal_memory_records for insert to authenticated
  with check ((select auth.uid()) = user_id);

create policy "Users update own universal memory"
  on public.universal_memory_records for update to authenticated
  using ((select auth.uid()) = user_id)
  with check ((select auth.uid()) = user_id);

create policy "Users delete own universal memory"
  on public.universal_memory_records for delete to authenticated
  using ((select auth.uid()) = user_id);

grant select, insert, update, delete on public.universal_memory_records to authenticated;
