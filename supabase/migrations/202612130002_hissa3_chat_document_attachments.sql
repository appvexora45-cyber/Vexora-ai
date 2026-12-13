-- HISSA 3: allow private document attachments in chat.
alter table public.message_attachments
  drop constraint if exists message_attachments_check,
  drop constraint if exists message_attachments_media_kind_check;

alter table public.message_attachments
  add constraint message_attachments_media_kind_check
    check (media_kind in ('image', 'video', 'file')),
  add constraint message_attachments_check
    check (
      (media_kind = 'image' and mime_type in ('image/jpeg', 'image/png', 'image/webp'))
      or
      (media_kind = 'video' and mime_type in ('video/mp4', 'video/webm'))
      or
      (media_kind = 'file' and mime_type in (
        'application/pdf',
        'text/plain',
        'application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation'
      ))
    );

update storage.buckets
set allowed_mime_types = (
  select array_agg(distinct mime_type)
  from unnest(coalesce(allowed_mime_types, array[]::text[]) || array[
    'application/pdf',
    'text/plain',
    'application/msword',
    'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
    'application/vnd.ms-excel',
    'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
    'application/vnd.ms-powerpoint',
    'application/vnd.openxmlformats-officedocument.presentationml.presentation'
  ]::text[]) as mime_type
)
where id = 'vexora-private-media';
