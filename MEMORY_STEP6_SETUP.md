# VEXORA Step 6 — Memory plugin

- Room stores memories locally first, including offline; explicit “Yaad rakho ke …” notes and offline chat turns are queued without network access.
- Short-term notes are namespaced per signed-in user (plus a separate guest namespace) so one account cannot recall another account’s local notes.
- Sync uploads in bounded batches, acknowledges only the exact version sent, resolves conflicts by `updated_at`, gives timestamped tombstones protection against stale active copies, and paginates cloud reads beyond the first 500 records.
- Sensitive-looking memories are filtered again on cloud recall before they can be passed to Gemini.
- Chat turns are captured with device timestamps; important facts are categorized as profile.
- "Yaad rakho ke ..." creates an explicit memory.
- A local safety filter rejects password, PIN, OTP, bank/card/account-like content.
- Search supports keywords, ISO dates (YYYY-MM-DD), today/aaj, yesterday/kal and previous Friday/Juma in Roman Urdu and Urdu script.
- Only up to six local matches for the current question are passed to Gemini.
- Supabase sync uses stable UUIDs and upsert-on-ID; timestamped tombstones sync deletes.

## Supabase setup
Apply `supabase/migrations/202612100002_memory_entries.sql` in Supabase Dashboard → SQL Editor for project `rykwytouxvwbguhoebiq`. RLS policies bind every operation to `auth.uid() = user_id`. Android uses only the publishable key and the signed-in user's access token.

## Test checklist
1. Sign in and open Memory.
2. Send chat messages and confirm timestamps.
3. Say "Yaad rakho ke mujhe chai pasand hai"; check category explicit.
4. Try to save a password, PIN, OTP, bank account or card number; verify it is rejected.
5. Save while offline; verify it remains in the list.
6. Reconnect and tap Sync now; verify one row in Supabase.
7. Search by keyword, "kal", and "pichle Juma".
8. Ask about a saved fact and then an unknown event; unknown recall must not be invented.
9. Edit, delete, and verify changes/deletes after sync.
10. Tap Sab delete, cancel, verify nothing changes; confirm, then verify all rows have deleted_at.
11. Switch accounts and verify short-term notes from the previous account are not visible or recalled.
12. Simulate an edit/delete during a sync and verify a stale cloud response cannot overwrite the newer local version.
13. Sign in as a different user and verify no cross-account visibility.

## Limitations
- Secret detection is a conservative local pattern filter, not a perfect classifier.
- Date parsing supports a small set of common English/Roman Urdu phrases.
- Sync is attempted after save/edit/delete, can be started with Sync now, and is also retried by a WorkManager periodic job when network connectivity is available (15-minute interval).
- GitHub Actions source-check workflow added: `:app:testDebugUnitTest` and `:app:lintDebug` (compile included). CI exposed two existing compile blockers while validating the integrated app: a missing `Composable` import in Plugins Hub and JVM setter-name clashes in MainActivity. Both were fixed; final rerun is pending. APK was not built, installed, or launched.
