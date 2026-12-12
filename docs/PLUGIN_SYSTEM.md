# VEXORA Hybrid Plugin System

## Lifecycle

```mermaid
flowchart TD
  A[User prompt] --> B{Internet available?}
  B -- No --> C[Offline keyword matcher]
  C --> D{Offline or hybrid plugin found?}
  D -- Yes --> E[Validate schema and execute locally]
  D -- No --> F[Explain unavailable / queue online work]
  B -- Yes --> G[Send compact tool schemas to model]
  G --> H{Model requested a tool?}
  H -- No --> I[Return final model response]
  H -- Yes --> J[PluginManager validates enabled plugin]
  J --> K[Execute plugin]
  K --> L[Append tool result]
  L --> G
  E --> M[Chat response]
  F --> M
  I --> M
```

## Layout

- `core/plugin-api`: BasePlugin contract, schemas, manager and model-agnostic tool loop.
- `plugins/device_control`, `plugins/local_notes_vault`, `plugins/low_data_web_fetcher`: isolated Android Gradle modules; each has its own source and build file.
- `plugins/<feature>/`: existing isolated Gradle plugin modules remain unchanged.
- Each new feature should keep its implementation, tests and manifest in its own module/folder; do not put feature logic in MainActivity.

## Contract

Each plugin exposes a stable id, user-facing name, AI-facing description, mode, tool input schemas and a suspend execute function. Modes are OFFLINE, ONLINE and HYBRID. PluginManager owns registration, enabled state, offline matching and durable pending requests.

The model adapter is intentionally provider-neutral. Implement ToolCallingModel with your Gemini/OpenAI endpoint and return structured ModelToolCall values. Do not pass provider API keys to the Android client.

## Starter plugins

- `device_control`: flashlight through the existing Torch plugin; Wi-Fi and Bluetooth open Android settings because recent Android versions restrict third-party apps from silently toggling radios; alarms open the system alarm UI for user confirmation.
- `local_notes_vault`: app-private SharedPreferences storage; notes stay on-device.
- `low_data_web_fetcher`: online-only, gzip-enabled, bounded response text. It is a fetch/extract primitive, not a full search engine or a safe HTML renderer.

## Integration notes

The current app already has a legacy `VexoraPlugin` / `PluginRegistry` contract used by the existing Plugins Hub and command router. This new `BasePlugin` API is additive to avoid breaking those integrations. Starter plugins are registered by VexoraApplication through PluginManager.discover. Offline matching is called from MainActivity's offline path; explicit web lookup intents are routed through PluginManager on the online path. Connect a concrete ToolCallingModel adapter to the authenticated chat function for fully model-selected multi-round calls; never instantiate Android plugins from a static/global initializer.

Before release, add tests for each plugin and connect `HybridToolCallingLoop` to the authenticated Supabase chat Edge Function. Keep RLS and server-side authorization as the security boundary.
