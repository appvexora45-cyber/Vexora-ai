-- Step 15: private Drop/Creative Media storage. Object names are
-- <auth.uid()>/<registered-device-id>/<random-file-name> and are never public.
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values (
  'vexora-private-media',
  'vexora-private-media',
  false,
  104857600,
  array['image/jpeg','image/png','image/webp','audio/webm','audio/mp4','audio/mpeg','video/mp4','video/webm']
)
on conflict (id) do update set
  public = false,
  file_size_limit = excluded.file_size_limit,
  allowed_mime_types = excluded.allowed_mime_types;

drop policy if exists "VEXORA media owner read" on storage.objects;
drop policy if exists "VEXORA media owner insert" on storage.objects;
drop policy if exists "VEXORA media owner update" on storage.objects;
drop policy if exists "VEXORA media owner delete" on storage.objects;

create policy "VEXORA media owner read" on storage.objects
for select to authenticated
using (
  bucket_id = 'vexora-private-media'
  and (storage.foldername(name))[1] = (select auth.uid())::text
  and exists (select 1 from public.continuity_devices d
    where d.user_id = (select auth.uid()) and d.device_id = (storage.foldername(name))[2] and d.revoked_at is null)
);
create policy "VEXORA media owner insert" on storage.objects
for insert to authenticated
with check (
  bucket_id = 'vexora-private-media'
  and (storage.foldername(name))[1] = (select auth.uid())::text
  and exists (select 1 from public.continuity_devices d
    where d.user_id = (select auth.uid()) and d.device_id = (storage.foldername(name))[2] and d.revoked_at is null)
);
create policy "VEXORA media owner update" on storage.objects
for update to authenticated
using (
  bucket_id = 'vexora-private-media'
  and (storage.foldername(name))[1] = (select auth.uid())::text
  and exists (select 1 from public.continuity_devices d
    where d.user_id = (select auth.uid()) and d.device_id = (storage.foldername(name))[2] and d.revoked_at is null)
)
with check (
  bucket_id = 'vexora-private-media'
  and (storage.foldername(name))[1] = (select auth.uid())::text
  and exists (select 1 from public.continuity_devices d
    where d.user_id = (select auth.uid()) and d.device_id = (storage.foldername(name))[2] and d.revoked_at is null)
);
create policy "VEXORA media owner delete" on storage.objects
for delete to authenticated
using (
  bucket_id = 'vexora-private-media'
  and (storage.foldername(name))[1] = (select auth.uid())::text
  and exists (select 1 from public.continuity_devices d
    where d.user_id = (select auth.uid()) and d.device_id = (storage.foldername(name))[2] and d.revoked_at is null)
);
comment on bucket storage.buckets is 'VEXORA private media bucket: user/device-scoped objects; signed URLs are issued only after authenticated ownership checks.';
