#!/usr/bin/env bash
set -euo pipefail

fail() { echo "FAIL: $*" >&2; exit 1; }
warn() { echo "MANUAL CHECK: $*"; }

command -v supabase >/dev/null || fail "Supabase CLI is required."
: "${SUPABASE_PROJECT_REF:?Set SUPABASE_PROJECT_REF}"
: "${SUPABASE_DB_URL:?Set SUPABASE_DB_URL to a direct or pooler PostgreSQL URL}"
command -v psql >/dev/null || fail "psql is required."
command -v node >/dev/null || fail "Node.js is required."

echo "Checking deployed Edge Function secret names (values are never printed)..."
secret_names="$(supabase secrets list --project-ref "$SUPABASE_PROJECT_REF" 2>/dev/null || true)"
grep -q 'GEMINI_API_KEY' <<<"$secret_names" || fail "GEMINI_API_KEY is not configured in Supabase project secrets."
grep -q 'SUPABASE_URL' <<<"$secret_names" || warn "SUPABASE_URL is normally injected by Supabase; verify Edge Function runtime."
grep -q 'SUPABASE_ANON_KEY' <<<"$secret_names" || warn "SUPABASE_ANON_KEY is normally injected by Supabase; verify Edge Function runtime."

echo "Checking database policies and private bucket configuration..."
psql "$SUPABASE_DB_URL" -v ON_ERROR_STOP=1 -At <<'SQL'
do $$
begin
  if not exists (select 1 from pg_policies where schemaname='storage' and tablename='objects' and policyname='VEXORA media owner read') then raise exception 'Missing private media read policy'; end if;
  if not exists (select 1 from pg_policies where schemaname='storage' and tablename='objects' and policyname='VEXORA media owner insert') then raise exception 'Missing private media insert policy'; end if;
  if not exists (select 1 from pg_policies where schemaname='public' and tablename='continuity_devices' and policyname='Devices are private to their owner') then raise exception 'Missing continuity device RLS policy'; end if;
  if not exists (select 1 from storage.buckets where id='vexora-private-media' and public=false) then raise exception 'Private media bucket missing or public'; end if;
end $$;
SQL

echo "PASS: configured secret name and database policy/bucket checks."
warn "Supabase Auth leaked-password protection is an Auth dashboard setting: verify Authentication > Settings > Password Security manually."
warn "Verify deployed chat/media Edge Functions, Gemini quota/model access, and real authenticated upload/download using two real accounts/devices."
