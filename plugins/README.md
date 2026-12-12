# VEXORA plugins

Har feature ka apna isolated folder/package hoga. Plugins `core/plugin/VexoraPlugin.kt` interface implement karenge; main UI feature-specific implementation par depend nahi karegi.

Registered app-level plugin adapters currently include Reminders & Alarms (`phone.reminders`) in `app/src/main/java/com/vexora/assistant/plugins/reminder` and Voice Recorder (`phone.recorder`) in `app/src/main/java/com/vexora/assistant/plugins/recorder`; both are registered by `VexoraPluginBootstrap`. Planned isolated modules: voice, reminders, memory, vision, offline, app-bridge, screen-operator.

## New hybrid runtime (additive)

The provider-neutral `BasePlugin` contract, `PluginManager`, offline keyword matcher, pending queue and bounded tool-calling orchestration live in `core/plugin-api`. Starter plugins are registered by `VexoraApplication`:
- `device_control`
- `local_notes_vault`
- `low_data_web_fetcher`

See `docs/PLUGIN_SYSTEM.md` for lifecycle, schema contract and security limitations.
