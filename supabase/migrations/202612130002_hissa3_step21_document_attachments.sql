-- HISSA 3 / Step 21: allow common document files in private chat attachments.
-- Binary content remains in the same private owner/device-scoped Storage bucket.

alter table public.message_attachments
  drop constraint if exists message_attachments_media_kind_check;
alter table public.message_attachments
  drop constraint if exists message_attachments_mime_type_check;

alter table public.message_attachments
  add constraint message_attachments_media_kind_check
  check (media_kind in ('image', 'video', 'file'));

alter table public.message_attachments
  add constraint message_attachments_mime_type_check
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
set allowed_mime_types = array_cat(
  coalesce(allowed_mime_types, array[]::text[]),
  array[
    'application/pdf',
    'text/plain',
    'application/msword',
    'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
    'application/vnd.ms-excel',
    'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
    'application/vnd.ms-powerpoint',
    'application/vnd.openxmlformats-officedocument.presentationml.presentation'
  ]::text[]
)
where id = 'vexora-private-media';

comment on column public.message_attachments.media_kind is
  'Attachment kind: image, video, or file. Object bytes are always stored in private owner/device-scoped Storage.';
