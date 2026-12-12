alter table public.continuity_session_snapshots
  drop constraint if exists continuity_session_snapshots_messages_check,
  drop constraint if exists continuity_session_snapshots_media_history_check;

alter table public.continuity_session_snapshots
  add constraint continuity_session_snapshots_messages_check
    check (jsonb_typeof(messages) = 'array' and octet_length(messages::text) <= 1048576),
  add constraint continuity_session_snapshots_media_history_check
    check (jsonb_typeof(media_history) = 'array' and octet_length(media_history::text) <= 1048576);

create or replace function public.sync_continuity_session_state(
  p_device_id text,
  p_active_chat_id text,
  p_mood text,
  p_messages jsonb,
  p_media_history jsonb default '[]'::jsonb
) returns jsonb
language plpgsql
set search_path = public
as $
declare
  v_user_id uuid := auth.uid();
  v_row public.continuity_session_snapshots%rowtype;
begin
  if v_user_id is null then raise exception 'Authentication required'; end if;
  if not exists (
    select 1 from public.continuity_devices d
    where d.user_id = v_user_id and d.device_id = p_device_id and d.revoked_at is null
  ) then raise exception 'Active registered device required'; end if;
  if p_mood is null or char_length(p_mood) not between 1 and 40 then raise exception 'Invalid mood'; end if;
  if jsonb_typeof(p_messages) <> 'array' or jsonb_array_length(p_messages) > 50
    or octet_length(p_messages::text) > 1048576 then raise exception 'Invalid conversation context'; end if;
  if jsonb_typeof(p_media_history) <> 'array' or jsonb_array_length(p_media_history) > 50
    or octet_length(p_media_history::text) > 1048576 then raise exception 'Invalid media history'; end if;
  if exists (
    select 1 from jsonb_array_elements(p_messages) as m(item)
    where coalesce(m.item->>'id','') = '' or coalesce(m.item->>'role','') not in ('user','assistant')
      or length(coalesce(m.item->>'content','')) > 12000
  ) then raise exception 'Invalid conversation message'; end if;
  if exists (
    select 1 from jsonb_array_elements(p_media_history) as m(item)
    where coalesce(m.item->>'url','') !~ '^https://'
  ) then raise exception 'Media history must contain HTTPS URLs'; end if;

  insert into public.continuity_session_snapshots(user_id, device_id, active_chat_id, mood, messages, media_history)
  values (
    v_user_id, p_device_id, p_active_chat_id, p_mood,
    (select coalesce(jsonb_agg(item order by item->>'created_at'), '[]'::jsonb)
      from (select distinct on (m.item->>'id') m.item as item
        from jsonb_array_elements(p_messages) as m(item)
        order by m.item->>'id', m.item->>'created_at' desc) dedup),
    p_media_history
  )
  on conflict (user_id) do update set
    device_id = excluded.device_id,
    active_chat_id = coalesce(excluded.active_chat_id, public.continuity_session_snapshots.active_chat_id),
    mood = excluded.mood,
    messages = (
      select coalesce(jsonb_agg(item order by item->>'created_at'), '[]'::jsonb)
      from (
        select distinct on (m.item->>'id') m.item as item
        from jsonb_array_elements(public.continuity_session_snapshots.messages || excluded.messages) as m(item)
        order by m.item->>'id', m.item->>'created_at' desc
      ) dedup
    ),
    media_history = (
      select coalesce(jsonb_agg(item order by item->>'created_at'), '[]'::jsonb)
      from (
        select distinct on (m.item->>'id') m.item as item
        from jsonb_array_elements(public.continuity_session_snapshots.media_history || excluded.media_history) as m(item)
        order by m.item->>'id', m.item->>'created_at' desc
      ) dedup
    ),
    updated_at = now(),
    version = public.continuity_session_snapshots.version + 1
  returning * into v_row;
  return to_jsonb(v_row);
end;
$;

revoke all on function public.sync_continuity_session_state(text, text, text, jsonb, jsonb) from public, anon;
grant execute on function public.sync_continuity_session_state(text, text, text, jsonb, jsonb) to authenticated;

  user_id uuid primary key references auth.users(id) on delete cascade,
  device_id text not null,
  active_chat_id text,
  mood text not null default 'jarvis' check (char_length(mood) between 1 and 40),
  messages jsonb not null default '[]'::jsonb check (jsonb_typeof(messages) = 'array' and octet_length(messages::text) <= 1048576),
  media_history jsonb not null default '[]'::jsonb check (jsonb_typeof(media_history) = 'array' and octet_length(media_history::text) <= 1048576),
  updated_at timestamptz not null default now(),
  version bigint not null default 1,
  foreign key (user_id, device_id) references public.continuity_devices(user_id, device_id) on delete cascade
);

alter table public.continuity_session_snapshots enable row level security;
create policy "Session snapshots are private to their owner" on public.continuity_session_snapshots
  for all to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
grant select, insert, update on public.continuity_session_snapshots to authenticated;

create or replace function public.sync_continuity_session_state(
  p_device_id text,
  p_active_chat_id text,
  p_mood text,
  p_messages jsonb,
  p_media_history jsonb default '[]'::jsonb
) returns jsonb
language plpgsql
set search_path = public
as $$
declare
  v_user_id uuid := auth.uid();
  v_row public.continuity_session_snapshots%rowtype;
begin
  if v_user_id is null then raise exception 'Authentication required'; end if;
  if not exists (
    select 1 from public.continuity_devices d
    where d.user_id = v_user_id and d.device_id = p_device_id and d.revoked_at is null
  ) then raise exception 'Active registered device required'; end if;
  if p_mood is null or char_length(p_mood) not between 1 and 40 then raise exception 'Invalid mood'; end if;
  if jsonb_typeof(p_messages) <> 'array' or jsonb_array_length(p_messages) > 50
    or octet_length(p_messages::text) > 1048576 then raise exception 'Invalid conversation context'; end if;
  if jsonb_typeof(p_media_history) <> 'array' or jsonb_array_length(p_media_history) > 50
    or octet_length(p_media_history::text) > 1048576 then raise exception 'Invalid media history'; end if;
  if exists (
    select 1 from jsonb_array_elements(p_messages) as m(item)
    where coalesce(m.item->>'id','') = '' or coalesce(m.item->>'role','') not in ('user','assistant')
      or length(coalesce(m.item->>'content','')) > 12000
  ) then raise exception 'Invalid conversation message'; end if;
  if exists (
    select 1 from jsonb_array_elements(p_media_history) as m(item)
    where coalesce(m.item->>'url','') !~ '^https://'
  ) then raise exception 'Media history must contain HTTPS URLs'; end if;

  insert into public.continuity_session_snapshots(user_id, device_id, active_chat_id, mood, messages, media_history)
  values (
    v_user_id, p_device_id, p_active_chat_id, p_mood,
    (select coalesce(jsonb_agg(item order by item->>'created_at'), '[]'::jsonb)
      from (select distinct on (m.item->>'id') m.item as item
        from jsonb_array_elements(p_messages) as m(item)
        order by m.item->>'id', m.item->>'created_at' desc) dedup),
    p_media_history
  )
  on conflict (user_id) do update set
    device_id = excluded.device_id,
    active_chat_id = coalesce(excluded.active_chat_id, public.continuity_session_snapshots.active_chat_id),
    mood = excluded.mood,
    messages = (
      select coalesce(jsonb_agg(item order by item->>'created_at'), '[]'::jsonb)
      from (
        select distinct on (m.item->>'id') m.item as item
        from jsonb_array_elements(public.continuity_session_snapshots.messages || excluded.messages) as m(item)
        order by m.item->>'id', m.item->>'created_at' desc
      ) dedup
    ),
    media_history = (
      select coalesce(jsonb_agg(item order by item->>'created_at'), '[]'::jsonb)
      from (
        select distinct on (m.item->>'id') m.item as item
        from jsonb_array_elements(public.continuity_session_snapshots.media_history || excluded.media_history) as m(item)
        order by m.item->>'id', m.item->>'created_at' desc
      ) dedup
    ),
    updated_at = now(),
    version = public.continuity_session_snapshots.version + 1
  returning * into v_row;
  return to_jsonb(v_row);
end;
$$;

revoke all on function public.sync_continuity_session_state(text, text, text, jsonb, jsonb) from public, anon;
grant execute on function public.sync_continuity_session_state(text, text, text, jsonb, jsonb) to authenticated;
