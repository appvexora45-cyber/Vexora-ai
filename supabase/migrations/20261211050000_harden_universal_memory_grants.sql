-- Keep browser memory private to authenticated users.
-- Remove broad default Data API grants and restore only required CRUD access.
revoke all on table public.universal_memory_records from anon;
revoke all on table public.universal_memory_records from authenticated;

grant select, insert, update, delete
  on table public.universal_memory_records
  to authenticated;
