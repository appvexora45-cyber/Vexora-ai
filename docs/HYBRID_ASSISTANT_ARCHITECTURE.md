# VEXORA Hybrid Assistant: Offline + Low-Data Online + Screen Operator

## 1. Runtime flow

~~~text
Wake word / typed command
        |
        v
Command normalizer + intent parser
        |
        +--> deterministic device intent? ---- yes ---> local plugin/action registry
        |                                             (no internet required)
        |
        +--> screen workflow? -----------------------> Accessibility screen operator
        |                                             inspect -> act -> verify -> next
        |
        +--> general knowledge / model task?
                    |
                    v
             Connectivity monitor
              /             \
     validated internet    no validated internet
             |                      |
             v                      v
      LOW-DATA ONLINE          OFFLINE FALLBACK
      compact prompt           local parser + saved memory
      short output              local help / TTS
      response cache            cloud-only feature unavailable
      timeout/error --------------------> OFFLINE FALLBACK
~~~

The Android app already has a live OfflineConnectivityMonitor. It uses Android's active network capabilities and NET_CAPABILITY_VALIDATED; the current enum calls the connected state ONLINE and the fallback state OFFLINE_FALLBACK. Treat the connected state as the product's low-data online mode in the UI. A validated network is not a guarantee that a particular model endpoint is reachable: every cloud request must still have a short timeout and route failures to the local response path. The monitor does not currently measure end-to-end model latency or automatically cache every model response.

Manual override should be a session preference, not a replacement for safety checks:
- Auto: follow the monitor and request health.
- Low-Data Online: attempt compact cloud requests when validated internet exists; on failure use local mode.
- Offline: never issue cloud requests for that session.
- Never show online merely because Wi-Fi is switched on; require validated internet.

## 2. Screen operator (Android Accessibility)

The project already contains a native AccessibilityService and workflow engine:
- plugins/accessibility/.../VexoraAccessibilityService.kt: reads visible text on explicit request, finds semantic nodes, taps, focuses editable fields, types, scrolls, and goes Back.
- plugins/accessibility/.../ScreenWorkflowEngine.kt: ordered steps, bounded retries/waits, cancellation, status callbacks, and authentication gates.
- app/.../CommandRouter.kt: opens apps and runs the screen workflow against the live accessibility service.
- app/src/main/res/xml/vexora_accessibility_service.xml and AndroidManifest.xml: service declaration and metadata.

Example command patterns supported by the workflow parser:
- open TikTok then scroll to find Like then click Like
- open TikTok then click Comment then type Great video then click Post
- open WhatsApp then focus Search then type Ali then click Ali

The workflow parser accepts a maximum of 20 ordered steps. It verifies each step result and stops on the first failed step. It does not use blind fixed screen coordinates: it looks for accessible text/labels and may use the latest vision frame for a fallback. Apps that hide controls from Accessibility, draw custom canvases, show CAPTCHA/protected surfaces, or change their UI may not be automatable. Do not bypass app security or anti-abuse controls.

### Social-action approval boundary

- Like/scroll/open are ordinary UI actions.
- A public Share, Post, Publish, Send, payment, deletion, call, SMS, or protected-settings target requires authentication/approval before the action.
- Opening the Comment composer and typing a draft is not the same as publishing it. The final Post/Send action is the approval boundary.
- User must enable VEXORA in Android Accessibility settings. Android and device-vendor background restrictions still apply; the user may need to foreground VEXORA or tap its persistent notification.

## 3. Offline A-Z command catalogue

The new OfflineAlphabetCommandCatalog.kt provides 26 groups and at least two command examples per letter. Each entry declares whether it maps to a local action, screen automation, a settings shortcut, or still needs a dedicated adapter. This avoids pretending an unimplemented command works.

| Letter | Command families |
|---|---|
| A | Open app; list apps |
| B | Bluetooth settings; pair device (adapter needed) |
| C | Camera/live media; camera analysis (vision session needed) |
| D | Display settings; date/time settings |
| E | Open email; type email draft |
| F | Flashlight on/off |
| G | Open gallery; search gallery (adapter needed) |
| H | Home screen (adapter needed); offline command help |
| I | Internet settings; check current mode |
| J | Tell joke; suggest song |
| K | Type with keyboard; keyboard settings |
| L | Local music; file manager |
| M | Compose SMS; send SMS with approval |
| N | Notification settings; read notifications (listener adapter needed) |
| O | Open app; list installed apps |
| P | Dial number; call contact |
| Q | Quick controls/settings; stop automation |
| R | Start recorder; list recordings |
| S | Read screen; scroll screen |
| T | Torch on/off |
| U | System settings; calculator |
| V | Read screen text; vision analysis |
| W | Wi-Fi settings; open browser |
| X | Back; cancel automation |
| Y | Open YouTube/TikTok; scroll next video |
| Z | Zero-data status; ZIP file (archive adapter needed) |

## 4. Folder structure

~~~text
app/src/main/java/com/vexora/assistant/
  core/network/
    OfflineConnectivityMonitor.kt    # validated network state
    LowDataRequestPolicy.kt          # compact prompt policy + opt-in LRU response cache
    NetworkGateway.kt                # network abstraction seam
  plugins/
    CommandIntentParser.kt            # deterministic natural-language parser
    OfflineCommandBrain.kt            # local intent -> ActionRequest
    OfflineAlphabetCommandCatalog.kt  # A-Z discovery/capability map
    UniversalActionRegistry.kt         # ordered local action dispatcher
    CommandRouter.kt                  # command orchestration
  MainActivity.kt                     # UI, voice and command handoff
  VexoraApplication.kt                # monitor/plugin bootstrap

plugins/accessibility/src/main/java/com/vexora/assistant/plugins/accessibility/
  VexoraAccessibilityService.kt       # semantic screen interaction
  ScreenNodeMatcher.kt                # accessible-node matching
  ScreenWorkflowEngine.kt             # bounded, verified step runner
  AccessibilityAutomationPlugin.kt   # plugin contract and tool execution
~~~

## 5. Starter code usage

A-Z catalogue lookup is local and deterministic:

~~~kotlin
val match = OfflineAlphabetCommandCatalog.findExact("open TikTok")
if (match != null) {
    val (letter, command) = match
    // Show the letter/category and the declared capability to the user.
    // Only dispatch when actionId is non-null and the matching handler exists.
    if (command.actionId != null && command.availability == OfflineCommandAvailability.LOCAL_ACTION) {
        // Existing CommandRouter / UniversalActionRegistry owns execution.
    }
}
~~~

Screen workflows use the existing parser/engine seam:

~~~kotlin
val steps = ScreenWorkflowParser.parse(
    "open TikTok then click Comment then type Great video then click Post"
) ?: return
val needsApproval = ScreenActionSecurityPolicy.requiresAuthentication(steps)
if (needsApproval && !userApprovedBiometricOrPin) return
// CommandRouter.executeVision(...) runs the ordered workflow and reports each step.
~~~

Do not invoke an actionId that has no registered handler. Entries marked NEEDS_ADAPTER are catalogue-only until their plugin is implemented.

## 6. Low-data online implementation checklist

The existing monitor provides the network signal; the online model gateway still needs these behaviors to be considered complete:
1. Use a single compact request envelope: normalized recent turns, no duplicated system prompt, and a short-answer instruction.
2. LowDataRequestPolicy prepares a whitespace-compacted prompt, rejects oversized prompts instead of silently truncating them, and supplies a 384-token output budget.
3. LowDataResponseCache provides an in-memory TTL/LRU cache with explicit allowCache opt-in. The AI request gateway still needs to call this helper; do not cache private chat, authentication, financial, or personal data.
4. On timeout, DNS failure, HTTP 5xx, or provider quota failure, stop waiting, return to local intent parsing, and display the mode switch.
5. Keep provider keys only in Supabase server-side secrets/Edge Functions; never put API keys in the Android APK.
6. Expose Auto / Low-Data Online / Offline in settings and show the current effective mode in the chat UI.

## 7. Verification and device acceptance

Automated checks:
- A-Z catalogue: all 26 letters, at least two entries each, case/whitespace-insensitive lookup, and honest adapter labels.
- Screen workflow: ordering, failure-stop, cancellation, retry bounds, and approval for Share/Post/Send while allowing Like and comment-draft entry.
- Connectivity resolver: validated network vs missing/unvalidated network; then test real endpoint timeout/fallback at the request gateway.

Physical-device acceptance:
- Enable VEXORA Accessibility manually.
- Test opening TikTok, scrolling, liking, entering a comment draft, and approving the final Post/Share action.
- Test WhatsApp search and typing; verify the final send requires approval.
- Turn off data/Wi-Fi and confirm local commands continue.
- Use a weak or captive network and confirm a failed model request falls back without freezing the UI.
- Confirm current mode and manual override in the UI.

This document and catalogue do not claim that every A-Z adapter, the low-data response cache, all social-app UI variants, or physical-device behavior is already complete. Those are explicit integration/verification tasks.
