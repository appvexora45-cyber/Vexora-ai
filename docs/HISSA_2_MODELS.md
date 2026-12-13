# HISSA 2 — Gemini model migration and media cost controls

Updated: 2026-12-13

## Model configuration

All provider credentials remain server-side in Supabase Edge Function secrets.

| Capability | Default model | Optional secret override |
|---|---|---|
| Chat | `gemini-3.8-flash` | `GEMINI_CHAT_MODEL` |
| Image understanding / analysis | `gemini-3.8-flash` | `GEMINI_VISION_MODEL` |
| Image generation | `gemini-3.1-flash-image` | `GEMINI_IMAGE_MODEL` |
| Live voice | `gemini-3.8-live` | `GEMINI_LIVE_MODEL` |

The old `gemini-2.5-flash` reference has been removed from the chat and image-analysis request paths. The Gemini API project/key entitlement has **not** been tested from this repository: the key is stored as a Supabase secret and must not be exposed in GitHub or chat. A successful live API request requires deploying the Edge Functions and running a minimal request using the secret in the owner's Supabase project.

## Paid media guard

Video generation uses `gemini-omni-1.2-flash` through the Gemini Interactions API (`v1beta/interactions`). It is paid usage. The `start_video` action now returns HTTP 403 unless the server secret `GEMINI_VIDEO_GENERATION_ENABLED=true` is explicitly configured. This branch does not set that secret and does not enable video generation.

Do not enable the flag without the account owner's explicit approval after reviewing current Google pricing and the project's billing tier.

## Published Google pricing snapshot

Prices are USD and can change. Confirm the current pricing page before enabling paid media.

- Gemini 3.1 Flash Image: paid-only for image output; approximately **$0.067 per 1K image**, **$0.101 per 2K**, and **$0.151 per 4K** on Standard pricing. No free-tier image-generation quota is listed for this model.
- Gemini Omni 1.2 Flash video: Google Cloud's November 5, 2026 announcement lists **$0.07 per second for 720p**. Approximate cost: 6 seconds = **$0.42**; 15 seconds = **$1.05**. Confirm resolution-specific price in Cloud pricing before production use.
- Gemini 3.8 Live: the Gemini API pricing page lists free-tier input/output as free of charge subject to model availability and project rate limits. Paid Standard pricing lists audio input at about **$0.005/minute** and audio output at about **$0.018/minute**; text tokens are billed separately if used.

## Verification limitations

- Source edits are committed on the feature branch; this does not deploy Supabase Edge Functions.
- The private `GEMINI_API_KEY` was not read, printed, or tested.
- Video generation remains disabled by default.
- Run the repository's Supabase/Deno checks and Android/web CI after opening the pull request.
