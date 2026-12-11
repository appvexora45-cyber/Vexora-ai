create extension if not exists pgcrypto;

create table if not exists public.continuity_devices (
  user_id uuid not null references auth.users(id) on delete cascade,
  device_id text not null check (char_length(device_id) between 8 and 120),
  label text not null check (char_length(label) between 1 and 80),
  platform text not null check (platform in ('android','ios','web','desktop','unknown')),
  created_at timestamptz not null default now(),
  last_seen_at timestamptz not null default now(),
  revoked_at timestamptz,
  primary key (user_id, device_id)
);

create table if not exists public.continuity_pairing_sessions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  source_device_id text not null,
  code_hash text not null check (code_hash ~ '^[0-9a-f]{64}$'),
  created_at timestamptz not null default now(),
  expires_at timestamptz not null,
  consumed_at timestamptz,
  paired_device_id text,
  foreign key (user_id, source_device_id) references public.continuity_devices(user_id, device_id) on delete cascade,
  foreign key (user_id, paired_device_id) references public.continuity_devices(user_id, device_id) on delete set null
);
create unique index if not exists continuity_pairing_code_hash_idx on public.continuity_pairing_sessions(code_hash);
create index if not exists continuity_pairing_user_expiry_idx on public.continuity_pairing_sessions(user_id, expires_at);

create table if not exists public.continuity_drop_items (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  source_device_id text not null,
  target_device_id text,
  kind text not null check (kind in ('note','command','link','image','voice','video','media')),
  payload jsonb not null check (jsonb_typeof(payload) = 'object' and octet_length(payload::text) <= 262144),
  created_at timestamptz not null default now(),
  expires_at timestamptz not null default (now() + interval '14 days'),
  delivered_at timestamptz,
  deleted_at timestamptz,
  foreign key (user_id, source_device_id) references public.continuity_devices(user_id, device_id) on delete cascade,
  foreign key (user_id, target_device_id) references public.continuity_devices(user_id, device_id) on delete cascade
);
create index if not exists continuity_drop_inbox_idx on public.continuity_drop_items(user_id, target_device_id, created_at desc)
  where delivered_at is null and deleted_at is null;

create table if not exists public.continuity_remote_actions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  source_device_id text not null,
  target_device_id text not null,
  action_name text not null check (action_name in ('open_app','set_torch','read_screen','tap_text','type_text','navigate_back','scroll_forward','continue_session')),
  arguments jsonb not null default '{}'::jsonb check (jsonb_typeof(arguments) = 'object' and octet_length(arguments::text) <= 16384),
  status text not null default 'pending' check (status in ('pending','approved','rejected','executed','failed','expired')),
  created_at timestamptz not null default now(),
  expires_at timestamptz not null default (now() + interval '2 minutes'),
  approved_at timestamptz,
  completed_at timestamptz,
  result_summary text,
  foreign key (user_id, source_device_id) references public.continuity_devices(user_id, device_id) on delete cascade,
  foreign key (user_id, target_device_id) references public.continuity_devices(user_id, device_id) on delete cascade
);
create index if not exists continuity_remote_inbox_idx on public.continuity_remote_actions(user_id, target_device_id, created_at)
  where status = 'pending';

alter table public.continuity_devices enable row level security;
alter table public.continuity_pairing_sessions enable row level security;
alter table public.continuity_drop_items enable row level security;
alter table public.continuity_remote_actions enable row level security;

create policy "Devices are private to their owner" on public.continuity_devices
  for all to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create policy "Pairing sessions are private to their owner" on public.continuity_pairing_sessions
  for all to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create policy "Drop items are private to their owner" on public.continuity_drop_items
  for all to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create policy "Remote actions are private to their owner" on public.continuity_remote_actions
  for all to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);

grant select, insert, update, delete on public.continuity_devices to authenticated;
grant select, insert, update, delete on public.continuity_pairing_sessions to authenticated;
grant select, insert, update, delete on public.continuity_drop_items to authenticated;
grant select, insert, update, delete on public.continuity_remote_actions to authenticated;

comment on table public.continuity_remote_actions is
  'A request queue only. The target device must independently require local Step 7 biometric/PIN approval before dispatch; database status is not proof of device-owner approval.';
