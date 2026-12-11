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
- Step 15 adds private Supabase Storage binary upload/download for image, voice, and video objects, owner/device-scoped object paths, short-lived signed URLs, and encrypted offline queues on Android and Web/PWA. Continuity records retain object paths rather than long-lived public URLs.
- Supabase RLS limits rows to the authenticated owner. For production multi-device revocation, device-bound authentication or a server-verified device credential is required; a client-provided device ID alone is not a security boundary.

## Remaining production validation

- Real-device validation on two authenticated devices is still required, including offline/online replay, expired and reused pairing codes, device revocation, and biometric/PIN denial.
- Step 15 implements private binary media upload/download and short-lived signed URL issuance in the Android and Web/PWA continuity flows. Live-project RLS, expiry, revocation, and cross-account tests remain required.
- iPhone support is through the Step 13 PWA. A separate native iOS application is not part of this branch.
- Confirm Supabase Auth leaked-password protection and production security settings in the project dashboard before public release.
- CI does not apply database migrations automatically. Both Step 14 migrations were applied to the connected VEXORA-ai Supabase project and the tables/RLS policies were verified.

## Manual browser test

1. Deploy the PWA over HTTPS and sign in with the same VEXORA account on a phone and laptop.
2. On the laptop, open Device Drop & Pairing and create a code. Enter it on the phone before it expires.
3. Send a note or HTTPS link from either device. On the other device press Refresh, inspect it, then select Mark received.
4. Put the sending browser offline, submit a note, reconnect, and verify the queued item appears in the other device's inbox.
5. Confirm that javascript: and data: URLs, unsupported types, and credential-like text are rejected.

## Important status

The Android and web implementation is wired in this branch: native pairing/Drop UI, encrypted Android offline queue, session snapshot restore/sync, locally Step 7-gated remote action requests, and Step 15 private binary media transfer are connected. End-to-end completion still depends on passing final Android CI and physical multi-device validation; private binary media transfer and native iOS remain out of scope.
