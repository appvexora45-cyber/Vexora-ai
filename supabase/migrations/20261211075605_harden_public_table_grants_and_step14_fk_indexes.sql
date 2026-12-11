-- Keep public application data accessible only through authenticated row-level policies.
revoke all privileges on all tables in schema public from anon;
revoke truncate, references, trigger on all tables in schema public from authenticated;

-- Apply the same least-privilege defaults to future public tables.
alter default privileges in schema public revoke all on tables from anon;
alter default privileges in schema public revoke truncate, references, trigger on tables from authenticated;

-- Cover the foreign-key columns flagged by the Supabase performance advisor.
create index if not exists continuity_drop_source_device_fk_idx
  on public.continuity_drop_items (user_id, source_device_id);
create index if not exists continuity_pairing_source_device_fk_idx
  on public.continuity_pairing_sessions (user_id, source_device_id);
create index if not exists continuity_pairing_paired_device_fk_idx
  on public.continuity_pairing_sessions (user_id, paired_device_id);
create index if not exists continuity_remote_action_source_device_fk_idx
  on public.continuity_remote_actions (user_id, source_device_id);
create index if not exists continuity_session_device_fk_idx
  on public.continuity_session_snapshots (user_id, device_id);
