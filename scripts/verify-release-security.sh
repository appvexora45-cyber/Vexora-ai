#!/usr/bin/env bash
set -euo pipefail

fail() { echo "FAIL: $*" >&2; exit 1; }
manual() { echo "MANUAL CHECK REQUIRED: $*"; }

command -v supabase >/dev/null || fail "Supabase CLI is required."
command -v psql >/dev/null || fail "psql is required."
command -v node >/dev/null || fail "Node.js is required."
: "${SUPABASE_PROJECT_REF:?Set SUPABASE_PROJECT_REF}"
: "${SUPABASE_DB_URL:?Set SUPABASE_DB_URL to a direct or pooler PostgreSQL URL}"

echo "Checking deployed Edge Function secret names (secret values are never printed)..."
secret_names="$(supabase secrets list --project-ref "$SUPABASE_PROJECT_REF" 2>/dev/null)" || fail "Could not read Supabase project secret names; check CLI login and project access."
grep -q 'GEMINI_API_KEY' <<<"$secret_names" || fail "GEMINI_API_KEY is not configured in Supabase project secrets."

echo "Checking client bundles for server-only credentials..."
if grep -RInE 'sb_secret_[A-Za-z0-9_-]+|service_role[[:space:]]*[:=]|AIza[0-9A-Za-z_-]{30,}' web/src web/config.js app/src/main 2>/dev/null; then
  fail "A server-only credential or Google API key pattern was found in client source."
fi

echo "Checking RLS, private bucket, and owner/device storage policies..."
psql "$SUPABASE_DB_URL" -v ON_ERROR_STOP=1 -At <<'SQL'
do $$
declare
  table_name text;
begin
  foreach table_name in array array['continuity_devices','continuity_pairing_sessions','continuity_drop_items','continuity_remote_actions','continuity_session_snapshots'] loop
    if not exists (
      select 1 from pg_class c join pg_namespace n on n.oid=c.relnamespace
      where n.nspname='public' and c.relname=table_name and c.relrowsecurity
    ) then raise exception 'RLS is not enabled on public.%', table_name; end if;
  end loop;
  if not exists (select 1 from storage.buckets where id='vexora-private-media' and public=false
    and file_size_limit=104857600) then raise exception 'Private media bucket missing, public, or has unexpected size limit'; end if;
  if not exists (select 1 from pg_policies where schemaname='storage' and tablename='objects' and policyname='VEXORA media owner read') then raise exception 'Missing private media read policy'; end if;
  if not exists (select 1 from pg_policies where schemaname='storage' and tablename='objects' and policyname='VEXORA media owner insert') then raise exception 'Missing private media insert policy'; end if;
  if not exists (select 1 from pg_policies where schemaname='storage' and tablename='objects' and policyname='VEXORA media owner update') then raise exception 'Missing private media update policy'; end if;
  if not exists (select 1 from pg_policies where schemaname='storage' and tablename='objects' and policyname='VEXORA media owner delete') then raise exception 'Missing private media delete policy'; end if;
  if to_regprocedure('public.vexora_has_active_device()') is null then raise exception 'Missing active-device RLS helper'; end if;
  if to_regprocedure('public.revoke_continuity_device(text)') is null then raise exception 'Missing guarded device revocation RPC'; end if;
end $$;
SQL

echo "PASS: secret-name, client-source, RLS, and private-bucket checks."
manual "Supabase Auth leaked-password protection: verify Authentication > Settings > Password Security is enabled."
manual "Test authenticated Gemini chat, live vision, and image/voice/video provider requests with real secrets and quotas."
manual "Test binary upload/download, expired signed URL refresh, device revocation, and two-device approval on physical devices."
