-- Step 15: enforce an active registered device on all continuity and Storage requests.
-- Clients send x-vexora-device-id; RLS checks that this device is currently active for auth.uid().
create or replace function public.vexora_request_device_id()
returns text
language sql
stable
set search_path = public, pg_temp
as $$
  select nullif(current_setting('request.headers', true)::jsonb ->> 'x-vexora-device-id', '')
$$;

create or replace function public.vexora_has_active_device()
returns boolean
language sql
stable
security definer
set search_path = public, pg_temp
set row_security = off
as $$
  select exists (
    select 1 from public.continuity_devices d
    where d.user_id = auth.uid()
      and d.device_id = public.vexora_request_device_id()
      and d.revoked_at is null
  )
$$;

revoke all on function public.vexora_request_device_id() from public, anon;
revoke all on function public.vexora_has_active_device() from public, anon;
grant execute on function public.vexora_request_device_id() to authenticated;
grant execute on function public.vexora_has_active_device() to authenticated;

-- The active device can revoke another device, but cannot un-revoke itself or another device.
create or replace function public.revoke_continuity_device(p_target_device_id text)
returns boolean
language plpgsql
security definer
set search_path = public, pg_temp
set row_security = off
as $$
declare
  v_requester text := public.vexora_request_device_id();
begin
  if auth.uid() is null or not public.vexora_has_active_device() then
    raise exception 'An active registered device is required';
  end if;
  if p_target_device_id is null or p_target_device_id = v_requester then
    raise exception 'Cannot revoke this device';
  end if;
  update public.continuity_devices
    set revoked_at = coalesce(revoked_at, now())
    where user_id = auth.uid() and device_id = p_target_device_id;
  return found;
end;
$$;
revoke all on function public.revoke_continuity_device(text) from public, anon;
grant execute on function public.revoke_continuity_device(text) to authenticated;

drop policy if exists "Devices are private to their owner" on public.continuity_devices;
drop policy if exists "Device self registration" on public.continuity_devices;
drop policy if exists "Active device reads devices" on public.continuity_devices;
drop policy if exists "Active device updates own heartbeat" on public.continuity_devices;
create policy "Device self registration" on public.continuity_devices
for insert to authenticated
with check (user_id = (select auth.uid()) and device_id = public.vexora_request_device_id());
create policy "Active device reads devices" on public.continuity_devices
for select to authenticated
using (user_id = (select auth.uid()) and public.vexora_has_active_device());
create policy "Active device updates own heartbeat" on public.continuity_devices
for update to authenticated
using (user_id = (select auth.uid()) and device_id = public.vexora_request_device_id() and public.vexora_has_active_device())
with check (user_id = (select auth.uid()) and device_id = public.vexora_request_device_id() and revoked_at is null);

drop policy if exists "Pairing sessions are private to their owner" on public.continuity_pairing_sessions;
create policy "Pairing sessions require active device" on public.continuity_pairing_sessions
for all to authenticated
using (user_id = (select auth.uid()) and public.vexora_has_active_device())
with check (user_id = (select auth.uid()) and public.vexora_has_active_device()
  and (source_device_id = public.vexora_request_device_id() or paired_device_id = public.vexora_request_device_id()));

drop policy if exists "Drop items are private to their owner" on public.continuity_drop_items;
create policy "Drop items require active device" on public.continuity_drop_items
for all to authenticated
using (user_id = (select auth.uid()) and public.vexora_has_active_device())
with check (user_id = (select auth.uid()) and public.vexora_has_active_device()
  and (source_device_id = public.vexora_request_device_id() or target_device_id = public.vexora_request_device_id() or target_device_id is null)
  and (target_device_id is null or exists (select 1 from public.continuity_devices d where d.user_id = (select auth.uid()) and d.device_id = target_device_id and d.revoked_at is null)));

drop policy if exists "Remote actions are private to their owner" on public.continuity_remote_actions;
create policy "Remote actions require active device" on public.continuity_remote_actions
for all to authenticated
using (user_id = (select auth.uid()) and public.vexora_has_active_device())
with check (user_id = (select auth.uid()) and public.vexora_has_active_device()
  and (source_device_id = public.vexora_request_device_id() or target_device_id = public.vexora_request_device_id())
  and exists (select 1 from public.continuity_devices d where d.user_id = (select auth.uid()) and d.device_id = target_device_id and d.revoked_at is null));

drop policy if exists "Session snapshots are private to their owner" on public.continuity_session_snapshots;
create policy "Session snapshots require active device" on public.continuity_session_snapshots
for all to authenticated
using (user_id = (select auth.uid()) and public.vexora_has_active_device())
with check (user_id = (select auth.uid()) and public.vexora_has_active_device()
  and device_id = public.vexora_request_device_id());

-- Recreate Storage policies with both an active requester and an active owner device.
drop policy if exists "VEXORA media owner read" on storage.objects;
drop policy if exists "VEXORA media owner insert" on storage.objects;
drop policy if exists "VEXORA media owner update" on storage.objects;
drop policy if exists "VEXORA media owner delete" on storage.objects;
create policy "VEXORA media owner read" on storage.objects
for select to authenticated
using (
  bucket_id = 'vexora-private-media'
  and (storage.foldername(name))[1] = (select auth.uid())::text
  and public.vexora_has_active_device()
  and exists (select 1 from public.continuity_devices d
    where d.user_id = (select auth.uid()) and d.device_id = (storage.foldername(name))[2] and d.revoked_at is null)
);
create policy "VEXORA media owner insert" on storage.objects
for insert to authenticated
with check (
  bucket_id = 'vexora-private-media'
  and (storage.foldername(name))[1] = (select auth.uid())::text
  and (storage.foldername(name))[2] = public.vexora_request_device_id()
  and public.vexora_has_active_device()
);
create policy "VEXORA media owner update" on storage.objects
for update to authenticated
using (
  bucket_id = 'vexora-private-media'
  and (storage.foldername(name))[1] = (select auth.uid())::text
  and (storage.foldername(name))[2] = public.vexora_request_device_id()
  and public.vexora_has_active_device()
)
with check (
  bucket_id = 'vexora-private-media'
  and (storage.foldername(name))[1] = (select auth.uid())::text
  and (storage.foldername(name))[2] = public.vexora_request_device_id()
  and public.vexora_has_active_device()
);
create policy "VEXORA media owner delete" on storage.objects
for delete to authenticated
using (
  bucket_id = 'vexora-private-media'
  and (storage.foldername(name))[1] = (select auth.uid())::text
  and public.vexora_has_active_device()
  and exists (select 1 from public.continuity_devices d
    where d.user_id = (select auth.uid()) and d.device_id = (storage.foldername(name))[2] and d.revoked_at is null)
);
