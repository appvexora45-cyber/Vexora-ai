create extension if not exists pgcrypto;
create table if not exists public.chats (
 id uuid primary key default gen_random_uuid(),
 user_id uuid not null references auth.users(id) on delete cascade,
 title text not null default 'New chat',
 created_at timestamptz not null default now(),
 updated_at timestamptz not null default now()
);
create table if not exists public.messages (
 id uuid primary key default gen_random_uuid(),
 chat_id uuid not null references public.chats(id) on delete cascade,
 user_id uuid not null references auth.users(id) on delete cascade,
 role text not null check (role in ('user','assistant')),
 content text not null check (length(content) between 1 and 20000),
 created_at timestamptz not null default now()
);
create index if not exists chats_user_updated_idx on public.chats(user_id,updated_at desc);
create index if not exists messages_chat_created_idx on public.messages(chat_id,created_at asc);
create or replace function public.set_chat_updated_at() returns trigger language plpgsql set search_path='' as $$
begin update public.chats set updated_at=now() where id=new.chat_id; return new; end; $$;
drop trigger if exists messages_update_chat_timestamp on public.messages;
create trigger messages_update_chat_timestamp after insert on public.messages for each row execute function public.set_chat_updated_at();
alter table public.chats enable row level security;
alter table public.messages enable row level security;
drop policy if exists "Users read own chats" on public.chats;
create policy "Users read own chats" on public.chats for select to authenticated using ((select auth.uid())=user_id);
drop policy if exists "Users create own chats" on public.chats;
create policy "Users create own chats" on public.chats for insert to authenticated with check ((select auth.uid())=user_id);
drop policy if exists "Users rename own chats" on public.chats;
create policy "Users rename own chats" on public.chats for update to authenticated using ((select auth.uid())=user_id) with check ((select auth.uid())=user_id);
drop policy if exists "Users delete own chats" on public.chats;
create policy "Users delete own chats" on public.chats for delete to authenticated using ((select auth.uid())=user_id);
drop policy if exists "Users read own messages" on public.messages;
create policy "Users read own messages" on public.messages for select to authenticated using ((select auth.uid())=user_id and exists(select 1 from public.chats c where c.id=chat_id and c.user_id=(select auth.uid())));
drop policy if exists "Users create own messages" on public.messages;
create policy "Users create own messages" on public.messages for insert to authenticated with check ((select auth.uid())=user_id and exists(select 1 from public.chats c where c.id=chat_id and c.user_id=(select auth.uid())));
drop policy if exists "Users delete own messages" on public.messages;
create policy "Users delete own messages" on public.messages for delete to authenticated using ((select auth.uid())=user_id and exists(select 1 from public.chats c where c.id=chat_id and c.user_id=(select auth.uid())));
grant select,insert,update,delete on public.chats to authenticated;
grant select,insert,delete on public.messages to authenticated;