-- HISSA 3 / Step 12: persist image/video attachment metadata for chat messages.
-- Binary files remain in the existing private 'vexora-private-media' Storage bucket.
-- Storage policies from Step 15 enforce owner + active-device access to the actual objects.

create unique index if not exists messages_id_user_id_uidx
  on public.messages (id, user_id);

create table if not exists public.message_attachments (
  id uuid primary key default gen_random_uuid(),
  message_id uuid not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  bucket_id text not null default 'vexora-private-media'
    check (bucket_id = 'vexora-private-media'),
  object_path text not null,
  media_kind text not null check (media_kind in ('image', 'video')),
  mime_type text not null check (
    (media_kind = 'image' and mime_type in ('image/jpeg', 'image/png', 'image/webp'))
    or
    (media_kind = 'video' and mime_type in ('video/mp4', 'video/webm'))
  ),
  size_bytes bigint not null check (size_bytes between 1 and 104857600),
  width_px integer check (width_px is null or width_px between 1 and 50000),
  height_px integer check (height_px is null or height_px between 1 and 50000),
  duration_ms bigint check (duration_ms is null or duration_ms between 1 and 86400000),
  created_at timestamptz not null default now(),
  constraint message_attachments_message_owner_fk
    foreign key (message_id, user_id)
    references public.messages (id, user_id) on delete cascade,
  constraint message_attachments_owner_path_check
    check (
      split_part(object_path, '/', 1) = user_id::text
      and split_part(object_path, '/', 2) ~ '^[A-Za-z0-9_-]{8,120}$'
      and split_part(object_path, '/', 3) ~ '^[A-Za-z0-9_.-]{1,128}$'
      and split_part(object_path, '/', 4) = ''
    )
);

create unique index if not exists message_attachments_object_path_uidx
  on public.message_attachments (bucket_id, object_path);
create index if not exists message_attachments_message_created_idx
  on public.message_attachments (message_id, created_at asc);
create index if not exists message_attachments_user_created_idx
  on public.message_attachments (user_id, created_at desc);

alter table public.message_attachments enable row level security;

drop policy if exists "Users read own message attachments" on public.message_attachments;
create policy "Users read own message attachments"
  on public.message_attachments for select to authenticated
  using (
    user_id = (select auth.uid())
    and public.vexora_has_active_device()
    and exists (
      select 1 from public.messages m
      where m.id = message_id and m.user_id = (select auth.uid())
    )
  );

drop policy if exists "Users create own message attachments" on public.message_attachments;
create policy "Users create own message attachments"
  on public.message_attachments for insert to authenticated
  with check (
    user_id = (select auth.uid())
    and public.vexora_has_active_device()
    and split_part(object_path, '/', 1) = (select auth.uid())::text
    and split_part(object_path, '/', 2) = public.vexora_request_device_id()
    and exists (
      select 1 from public.messages m
      where m.id = message_id and m.user_id = (select auth.uid())
    )
  );

drop policy if exists "Users delete own message attachments" on public.message_attachments;
create policy "Users delete own message attachments"
  on public.message_attachments for delete to authenticated
  using (
    user_id = (select auth.uid())
    and public.vexora_has_active_device()
    and exists (
      select 1 from public.messages m
      where m.id = message_id and m.user_id = (select auth.uid())
    )
  );

revoke all on public.message_attachments from anon, authenticated;
grant select, insert, delete on public.message_attachments to authenticated;

comment on table public.message_attachments is
  'Private image/video attachment metadata for chat messages. File bytes are stored in the private vexora-private-media bucket; signed URLs are short-lived and owner/device-scoped.';
