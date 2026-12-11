# Step 14 — Cross-device continuity

## Implemented in this branch

- Private Supabase tables for device registrations, one-time pairing sessions, Drop items and remote-action requests. Every table has RLS and authenticated-user ownership policies.
- Browser/PWA pairing with a short-lived, single-use 10-character code. Both clients must be signed into the same VEXORA account.
- Browser Drop send/inbox for notes, command text, links and HTTPS media URLs. Binary media is referenced by URL; the browser does not upload large media blobs through PostgREST.
- Browser offline Drop queue (bounded to 50 items) stored locally and replayed after the browser comes online.
- Sensitive credential-like text is rejected by the Drop validator. Media and link payloads must use HTTPS.
- Android RemoteActionCoordinator contract validates target device, short expiry, allow-listed action, one-time replay guard, and requires a local Step 7 biometric/PIN approval callback before execution.
- Web syntax checks and unit tests cover payload validation, HTTPS-only media links, pairing-code length/CSPRNG use, and stable device identity. Android unit tests cover remote action target/expiry/allow-list/approval/replay behavior.

## Security boundaries

- Pairing is account-scoped; it is not anonymous device enrollment. Both devices must sign into the same authenticated Supabase user. The client device ID is not hardware-backed, so this association is not a device-bound security credential.
- The remote-action table is a request queue, not an execution channel. A row's status is never treated as biometric approval. The receiving native device must call RemoteActionCoordinator with its real Step 7 security plugin adapter and a persistent atomic replay guard.
- Do not add a browser path that executes Android device commands. The browser may create requests only.
- Drop stores text or HTTPS URLs, not raw media bytes. Use private Supabase Storage objects and short-lived signed URLs before sending private media.
- Supabase RLS limits rows to the authenticated owner. For production multi-device revocation, device-bound authentication or a server-verified device credential is required; a client-provided device ID alone is not a security boundary.

## Remaining integration / validation

- Wire the Android repository, persistent replay guard and Step 7 biometric/PIN adapter into MainActivity with a foreground approval UI and lifecycle trigger; the repository and adapter are implemented but not yet exposed through app screens.
- Add Android native Drop send/receive UI and schedule durable local offline queue replay; the encrypted repository queue is implemented but no screen/worker currently invokes it.
- Add iOS native integration if a native iOS app is shipped; the current iPhone path is the Step 13 PWA.
- Synchronize active chat/session continuation and mood/persona state, not only the existing Step 13 memory records.
- Add private Storage upload/download for image, voice and video media.
- Migration has been applied to the connected VEXORA-ai Supabase project; verify the target environment before production release. CI does not apply database migrations automatically.
- Test two real devices, including browser refresh, offline/online replay, expired/reused pairing codes, revoked sessions, and biometric/PIN denial.

## Manual browser test

1. Deploy the PWA over HTTPS and sign in with the same VEXORA account on a phone and laptop.
2. On the laptop, open Device Drop & Pairing and create a code. Enter it on the phone before it expires.
3. Send a note or HTTPS link from either device. On the other device press Refresh, inspect it, then select Mark received.
4. Put the sending browser offline, submit a note, reconnect, and verify the queued item appears in the other device's inbox.
5. Confirm that javascript: and data: URLs, unsupported types, and credential-like text are rejected.

## Important status

This branch is a Step 14 implementation slice, not a claim of end-to-end completion. Remote action execution, native Android Drop UI, cross-device active-session continuity, native iOS integration, and physical-device validation remain blocked on the integration work above.
