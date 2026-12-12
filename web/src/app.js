import { detectPlatform, capabilityGuidance } from "./core/platform.js";
import { MoodPersonaEngine } from "./core/persona.js";
import { parseCommand, dispatchCommand } from "./core/commands.js";
import { BrowserMemoryStore, syncStore } from "./core/storage.js";
import { AssistantApiClient, MediaGenerationClient } from "./core/providers.js";
import { SupabaseAuthClient } from "./core/auth.js";
import { SupabaseMemorySyncAdapter } from "./core/supabase-memory.js";
import { openCamera, shareScreen, stopMedia } from "./core/media.js";
import { ContinuityClient } from "./core/continuity.js";
import { uploadPrivateMedia, downloadPrivateMedia, flushOfflineMedia } from "./core/private-media.js";

const $ = id => document.getElementById(id);
const persona = new MoodPersonaEngine();
const memory = new BrowserMemoryStore();
let generatedObjectUrl = null;
const config = window.VEXORA_CONFIG ?? {};
const authClient = config.supabaseUrl && config.supabasePublishableKey
  ? new SupabaseAuthClient({ url: config.supabaseUrl, publishableKey: config.supabasePublishableKey })
  : null;
const tokenProvider = authClient ? () => authClient.getAccessToken() : undefined;
const assistantClient = authClient && config.assistantEndpoint
  ? new AssistantApiClient({ endpoint: config.assistantEndpoint, tokenProvider, publishableKey: config.supabasePublishableKey })
  : null;
const mediaClient = authClient && config.mediaGenerationEndpoint
  ? new MediaGenerationClient({ endpoint: config.mediaGenerationEndpoint, tokenProvider, publishableKey: config.supabasePublishableKey })
  : null;
const syncAdapter = authClient
  ? new SupabaseMemorySyncAdapter({ url: config.supabaseUrl, publishableKey: config.supabasePublishableKey, auth: authClient })
  : null;
const capabilities = detectPlatform();
function capabilitiesPlatform() { return capabilities.isIOS ? "ios" : capabilities.isAndroid ? "android" : "desktop"; }
const continuityClient = authClient ? new ContinuityClient({ url: config.supabaseUrl, publishableKey: config.supabasePublishableKey, auth: authClient, platform: capabilitiesPlatform(), deviceLabel: navigator.userAgent }) : null;
let activeStream = null;
let installPrompt = null;
let recognition = null;
const AI_PREF_KEY = "vexora-ai-provider-settings-v1";
let aiSettings = (() => { try { return JSON.parse(localStorage.getItem(AI_PREF_KEY) || "{\"department\":\"chat\",\"preferred_provider\":\"auto\"}"); } catch { return { department:"chat", preferred_provider:"auto" }; } })();
let aiProviders = [];
let verifiedAuthUser = null;
let offlineCachedUser = null;

function renderAiProviderOptions() {
  const department = $("ai-department"), provider = $("ai-provider");
  if (!department || !provider) return;
  department.value = aiSettings.department === "coding" ? "coding" : "chat";
  const compatible = aiProviders.filter(item => item.departments?.includes(department.value));
  provider.replaceChildren(new Option("Automatic (free-tier routes only)", "auto"));
  compatible.forEach(item => { const option = new Option(item.name + (item.active ? "" : " · key missing") + (!item.auto_eligible ? " · manual (billing/credits may apply)" : ""), item.id); option.disabled = !item.active; provider.add(option); });
  if (!compatible.some(item => item.id === aiSettings.preferred_provider && item.active)) aiSettings.preferred_provider = "auto";
  provider.value = aiSettings.preferred_provider;
}
async function saveAiSettings() {
  aiSettings.department = $("ai-department")?.value === "coding" ? "coding" : "chat";
  aiSettings.preferred_provider = $("ai-provider")?.value || "auto";
  localStorage.setItem(AI_PREF_KEY, JSON.stringify(aiSettings));
  if (assistantClient && await authClient?.getSession()) {
    try {
      const result = await assistantClient.saveSettings({ department: aiSettings.department, preferredProvider: aiSettings.preferred_provider });
      aiSettings = result.settings || aiSettings;
      localStorage.setItem(AI_PREF_KEY, JSON.stringify(aiSettings));
      if ($("ai-provider-status")) $("ai-provider-status").textContent = "Settings saved securely to your VEXORA account.";
    } catch (error) {
      if ($("ai-provider-status")) $("ai-provider-status").textContent = "Saved on this device; cloud sync pending: " + error.message;
    }
  } else if ($("ai-provider-status")) $("ai-provider-status").textContent = "Saved on this device. Sign in to sync settings to your account.";
}
async function loadAiSettings() {
  renderAiProviderOptions();
  if (!assistantClient || !(await authClient?.getSession())) return;
  try {
    const result = await assistantClient.getSettings();
    aiProviders = Array.isArray(result.providers) ? result.providers : [];
    aiSettings = result.settings || aiSettings;
    localStorage.setItem(AI_PREF_KEY, JSON.stringify(aiSettings));
    renderAiProviderOptions();
    if ($("ai-provider-status")) $("ai-provider-status").textContent = aiProviders.filter(item => item.active).length + " providers configured on the server. " + (result.settings_storage_available ? "Cloud settings sync is enabled." : "Apply the Supabase preferences migration to enable cloud sync.") + " Secrets are never sent to this browser.";
  } catch (error) {
    if ($("ai-provider-status")) $("ai-provider-status").textContent = "Using saved device settings; server registry unavailable: " + error.message;
  }
}
$("ai-department")?.addEventListener("change", async () => { renderAiProviderOptions(); await saveAiSettings(); });
$("ai-provider")?.addEventListener("change", saveAiSettings);

function toast(message) {
  const el = $("toast");
  el.textContent = message;
  el.classList.add("show");
  setTimeout(() => el.classList.remove("show"), 2600);
}
async function addMessage(role, text, persist = true) {
  const node = document.createElement("div");
  node.className = `message ${role}`;
  const label = document.createElement("small");
  label.textContent = role === "user" ? "YOU" : `VEXORA · ${persona.mood}`;
  const body = document.createElement("span");
  body.textContent = text;
  node.append(label, body);
  $("conversation").append(node);
  node.scrollIntoView({ block: "nearest" });
  const eventCount = $("event-count");
  if (eventCount) eventCount.textContent = `${$("conversation").children.length} EVENTS`;
  const orb = $("arc-orb");
  if (orb) orb.dataset.state = role === "user" ? "processing" : "responding";
  if (persist) await memory.saveMessage(role, text);
}
function speak(text) {
  if (!capabilities.speechOutput) return;
  const utterance = new SpeechSynthesisUtterance(text);
  utterance.rate = 1;
  const orb = $("arc-orb");
  const caption = $("orb-caption");
  if (orb) orb.dataset.state = "speaking";
  if (caption) caption.textContent = "VEXORA CORE · SPEAKING";
  utterance.onend = utterance.onerror = () => {
    if (orb) orb.dataset.state = "standby";
    if (caption) caption.textContent = "VEXORA CORE · STANDBY";
  };
  speechSynthesis.cancel();
  speechSynthesis.speak(utterance);
}
function renderCapabilities() {
  $("platform-label").textContent = capabilities.isIOS ? "iPhone / iPad" : capabilities.isAndroid ? "Android browser" : "Desktop browser";
  const list = $("capability-list");
  const items = [
    [capabilities.camera, "Camera access"],
    [capabilities.screenShare, "Screen sharing"],
    [capabilities.speechInput, "Voice input"],
    [capabilities.speechOutput, "Voice output"],
    [capabilities.isPwa, "Installed PWA"]
  ];
  list.replaceChildren(...items.map(([ok, label]) => {
    const li = document.createElement("li");
    li.textContent = `${ok ? "✓" : "—"} ${label}`;
    return li;
  }));
  const signedIn = Boolean(authClient?.readSession()?.access_token);
  const networkLabel = signedIn && navigator.onLine ? "CONNECTED" : navigator.onLine ? "ONLINE" : "OFFLINE";
  const networkDetail = signedIn && navigator.onLine ? "Supabase session available" : navigator.onLine ? "Local-first connection" : "Local memory · queued sync";
  $("connection-status").textContent = signedIn
    ? (navigator.onLine ? "Supabase connected · online" : "Offline · local memory available")
    : (navigator.onLine ? "Online · local-first" : "Offline · local mode");
  if ($("hud-network")) $("hud-network").textContent = networkLabel;
  if ($("hud-network-detail")) $("hud-network-detail").textContent = networkDetail;
  if ($("hud-voice")) $("hud-voice").textContent = capabilities.speechInput || capabilities.speechOutput ? "AVAILABLE" : "LIMITED";
  if ($("hud-voice-detail")) $("hud-voice-detail").textContent = `Input ${capabilities.speechInput ? "on" : "off"} · output ${capabilities.speechOutput ? "on" : "off"}`;
  if ($("hud-vision")) $("hud-vision").textContent = capabilities.camera || capabilities.screenShare ? "AVAILABLE" : "LIMITED";
  if ($("hud-vision-detail")) $("hud-vision-detail").textContent = `Camera ${capabilities.camera ? "on" : "off"} · screen ${capabilities.screenShare ? "on" : "off"}`;
  if ($("hud-persona")) $("hud-persona").textContent = String(persona.mood ?? "JARVIS").toUpperCase();
  if ($("hud-persona-detail")) $("hud-persona-detail").textContent = "Adaptive response engine";
  for (const hint of capabilityGuidance(capabilities)) console.info(hint);
}
async function refreshContinuityInbox() {
  if (!continuityClient || !(await authClient?.getSession())) return;
  await flushBrowserMediaQueue();
  try {
    const items = await continuityClient.inbox();
    const list = $("drop-inbox");
    list.replaceChildren(...items.map(item => {
      const li = document.createElement("li");
      const title = document.createElement("strong");
      title.textContent = item.kind.toUpperCase() + " · " + new Date(item.created_at).toLocaleString();
      const body = document.createElement("p");
      if (item.payload?.object_path) {
        const download = document.createElement("button");
        download.type = "button"; download.className = "quiet-button"; download.textContent = "Download private media";
        download.addEventListener("click", async () => {
          try {
            const result = await downloadPrivateMedia({
              url: config.supabaseUrl, publishableKey: config.supabasePublishableKey,
              auth: authClient, deviceId: continuityClient.id, objectPath: item.payload.object_path
            });
            const objectUrl = URL.createObjectURL(result.blob);
            const link = document.createElement("a");
            link.href = objectUrl; link.download = "vexora-private-media";
            link.click();
            setTimeout(() => URL.revokeObjectURL(objectUrl), 30000);
          } catch (error) { toast("Private media download failed: " + error.message); }
        });
        body.textContent = item.payload.mime_type ?? "Private media attachment";
        body.append(document.createElement("br"), download);
      } else if (item.payload?.url) {
        const link = document.createElement("a");
        link.href = item.payload.url; link.textContent = item.payload.url;
        link.target = "_blank"; link.rel = "noopener noreferrer";
        body.append(link);
      } else body.textContent = item.payload?.text ?? "Empty handoff";
      const received = document.createElement("button");
      received.type = "button"; received.className = "quiet-button"; received.textContent = "Mark received";
      received.addEventListener("click", async () => {
        try { await continuityClient.markDelivered(item.id); await refreshContinuityInbox(); }
        catch (error) { toast("Could not mark handoff received: " + error.message); }
      });
      li.append(title, body, received);
      return li;
    }));
    if (!items.length) {
      const empty = document.createElement("li"); empty.textContent = "No incoming drops."; list.append(empty);
    }
  } catch (error) { toast("Drop inbox unavailable: " + error.message); }
}
async function refreshContinuityDevices() {
  if (!continuityClient) return;
  const devices = await continuityClient.devices();
  const list = $("continuity-devices");
  const select = $("remote-target");
  const previous = select.value;
  list.replaceChildren(...devices.map(device => {
    const li = document.createElement("li");
    const label = document.createElement("span");
    label.textContent = device.label + " · " + device.platform + " · " + new Date(device.last_seen_at).toLocaleString();
    const revoke = document.createElement("button");
    revoke.type = "button"; revoke.className = "quiet-button"; revoke.textContent = "Revoke";
    revoke.addEventListener("click", async () => {
      try { await continuityClient.revokeDevice(device.device_id); await refreshContinuityDevices(); toast("Device access revoked."); }
      catch (error) { toast("Could not revoke device: " + error.message); }
    });
    li.append(label, revoke);
    return li;
  }));
  select.replaceChildren(new Option("Choose a paired device", ""));
  for (const device of devices) select.add(new Option(device.label + " · " + device.platform, device.device_id));
  if (devices.some(device => device.device_id === previous)) select.value = previous;
  if (!devices.length) { const empty = document.createElement("li"); empty.textContent = "No other devices registered."; list.append(empty); }
}
async function refreshContinuityUI() {
  const panel = $("continuity-panel");
  if (!panel) return;
  const signedIn = Boolean(await authClient?.getSession());
  panel.hidden = !signedIn || !continuityClient;
  if (signedIn && continuityClient) {
    try { await continuityClient.register(); await refreshContinuityDevices(); await refreshContinuityInbox(); }
    catch (error) { toast("Device continuity unavailable: " + error.message); }
  }
}
$("pairing-create")?.addEventListener("click", async () => {
  try {
    const invite = await continuityClient.createPairingCode();
    $("pairing-code").textContent = invite.code + " · expires " + new Date(invite.expiresAt).toLocaleTimeString();
  } catch (error) { toast("Could not create pairing code: " + error.message); }
});
$("pair-form")?.addEventListener("submit", async event => {
  event.preventDefault();
  try {
    const result = await continuityClient.pairWithCode($("pair-code").value);
    $("pair-code").value = "";
    toast(result.paired ? "This device is paired to your VEXORA account." : "Pairing failed.");
    await refreshContinuityUI();
  } catch (error) { toast("Pairing failed: " + error.message); }
});
$("drop-form")?.addEventListener("submit", async event => {
  event.preventDefault();
  try {
    await continuityClient.sendDrop($("drop-kind").value, $("drop-value").value);
    $("drop-value").value = "";
    toast("Drop queued securely for your other VEXORA devices.");
  } catch (error) { toast("Drop could not be sent: " + error.message); }
});
$("refresh-drops")?.addEventListener("click", refreshContinuityInbox);
$("upload-private-media")?.addEventListener("click", async () => {
  try {
    if (!continuityClient || !(await authClient?.getSession())) throw new Error("Sign in before uploading media.");
    const file = $("drop-file")?.files?.[0];
    if (!file) throw new Error("Choose an image, voice clip, or video first.");
    const kind = file.type.startsWith("image/") ? "image" : file.type.startsWith("audio/") ? "voice" : file.type.startsWith("video/") ? "video" : "";
    if (!kind) throw new Error("Unsupported media type.");
    const result = await uploadPrivateMedia({
      url: config.supabaseUrl, publishableKey: config.supabasePublishableKey,
      auth: authClient, deviceId: continuityClient.id, blob: file, kind
    });
    if (result.queued) {
      toast("Media encrypted and queued locally; it will upload when you reconnect.");
    } else {
      await continuityClient.sendPrivateMediaDrop(kind, result.objectPath, file.type);
      toast("Private media uploaded and shared with your devices.");
    }
    $("drop-file").value = "";
    await refreshContinuityInbox();
  } catch (error) { toast("Private media upload failed: " + error.message); }
});
async function flushBrowserMediaQueue() {
  if (!continuityClient || !authClient || !navigator.onLine) return;
  try {
    const count = await flushOfflineMedia({
      url: config.supabaseUrl, publishableKey: config.supabasePublishableKey,
      auth: authClient, deviceId: continuityClient.id, continuityClient
    });
    if (count) toast(`Uploaded ${count} queued private media file(s).`);
  } catch (error) { console.warn("Offline media replay pending:", error.message); }
}
window.addEventListener("online", () => {
  renderCapabilities();
  flushBrowserMediaQueue();
  continuityClient?.flushOfflineQueue().catch(error => console.warn("Drop replay pending:", error.message));
});
window.addEventListener("offline", renderCapabilities);
window.addEventListener("pagehide", () => { if (generatedObjectUrl) URL.revokeObjectURL(generatedObjectUrl); });

$("remote-action-form")?.addEventListener("submit", async event => {
  event.preventDefault();
  try {
    const target = $("remote-target").value;
    const action = $("remote-action").value;
    const argument = $("remote-argument").value.trim();
    if (!target) throw new Error("Choose a paired device.");
    const args = {};
    if (action === "open_app") args.app = argument;
    if (action === "tap_text" || action === "type_text") args.text = argument;
    if (["open_app", "tap_text", "type_text"].includes(action) && !argument) throw new Error("Enter the app name or text.");
    await continuityClient.requestRemoteAction(target, action, args);
    $("remote-argument").value = "";
    toast("Request sent. The target device must approve it locally.");
  } catch (error) { toast("Remote action request failed: " + error.message); }
});
$("refresh-devices")?.addEventListener("click", async () => {
  try { await refreshContinuityDevices(); } catch (error) { toast("Device list unavailable: " + error.message); }
});


async function syncContinuitySession() {
  if (!continuityClient || !(await authClient?.getSession())) return;
  try {
    const messages = await memory.messages(50);
    const mediaHistory = await memory.mediaHistory(50);
    await continuityClient.syncSessionState({
      mood: persona.mood,
      messages,
      mediaHistory
    });
  } catch (error) {
    console.warn("Cross-device session sync pending:", error.message);
  }
}
async function handleMessage(raw) {
  const command = parseCommand(raw);
  let reply = "";
  let cloudUnavailable = false;
  if (command.type === "chat") {
    const session = await authClient?.getSession();
    if (session && assistantClient) {
      try {
        const history = await memory.messages(30);
        const result = await assistantClient.sendMessage({ message: raw, history, mood: persona.mood, department: aiSettings.department, preferredProvider: aiSettings.preferred_provider });
        if (result.provider && $("ai-provider-status")) $("ai-provider-status").textContent = "Using " + result.provider + " · " + (result.model || "model") + (result.fallbacks?.length ? " · backup route used" : "");
        reply = result.reply;
      } catch (error) {
        cloudUnavailable = true;
        toast("Cloud AI unavailable: " + error.message);
      }
    } else {
      cloudUnavailable = true;
    }
  }
  if (!reply && command.type === "chat" && cloudUnavailable) {
    const terms = raw.toLocaleLowerCase().match(/[a-z0-9\\u0600-\\u06ff]{3,}/g) ?? [];
    const history = await memory.messages(60);
    const related = history.filter(item =>
      item.role === "user" && item.content !== raw &&
      terms.some(term => item.content.toLocaleLowerCase().includes(term))
    ).slice(-3);
    reply = related.length
      ? "Cloud AI abhi offline hai. Local chat history mein yeh milta-julta context mila:\\n" +
        related.map(item => "• " + item.content).join("\\n")
      : "Main abhi offline mode mein hoon. Aapka message is device par save ho gaya hai. Cloud AI internet wapas aane par dobara available hoga.";
  }
  if (!reply) reply = dispatchCommand(command, persona);
  if (!reply) return;
  await addMessage("assistant", reply);
  await memory.savePreference("mood", persona.mood);
  await syncContinuitySession();
  speak(reply);
}
$("chat-form").addEventListener("submit", async event => {
  event.preventDefault();
  const input = $("message-input");
  const value = input.value.trim();
  if (!value) return;
  await addMessage("user", value);
  input.value = "";
  await handleMessage(value);
});
document.querySelectorAll("[data-prompt]").forEach(button => button.addEventListener("click", async () => {
  const value = button.dataset.prompt;
  await addMessage("user", value);
  await handleMessage(value);
}));
$("memory-toggle").addEventListener("click", async () => {
  $("memory-panel").hidden = false;
  await renderNotes();
});
$("close-memory").addEventListener("click", () => { $("memory-panel").hidden = true; });
$("sync-memory").addEventListener("click", async () => {
  if (!syncAdapter || !(await authClient?.getSession())) return toast("Sign in to sync your VEXORA memory.");
  try { await syncStore(memory, syncAdapter); await renderNotes(); toast("Memory synced securely with Supabase."); }
  catch (error) { toast(`Memory sync failed: ${error.message}`); }
});
$("media-form").addEventListener("submit", async event => {
  event.preventDefault();
  const button = $("generate-media");
  button.disabled = true; button.textContent = "Generating…";
  try {
    const kind = $("media-kind").value;
    const prompt = $("media-prompt").value.trim();
    if (!mediaClient) throw new Error("Media generation backend is not configured.");
    if (!(await authClient?.getSession())) throw new Error("Sign in to generate AI media.");
    const media = await mediaClient.generate({ kind, prompt });
    const host = $("generated-media");
    if (generatedObjectUrl) URL.revokeObjectURL(generatedObjectUrl);
    generatedObjectUrl = media.url.startsWith("blob:") ? media.url : null;
    host.replaceChildren();
    const preview = document.createElement(media.kind === "image" ? "img" : media.kind === "video" ? "video" : "audio");
    preview.src = media.url; preview.controls = media.kind !== "image"; preview.alt = media.kind === "image" ? "Generated VEXORA media" : "";
    if (media.kind === "video") preview.playsInline = true;
    const download = document.createElement("a"); download.href = media.url; download.download = media.filename; download.textContent = "Download media"; download.rel = "noopener";
    const share = document.createElement("button"); share.type = "button"; share.className = "quiet-button"; share.textContent = "Share";
    share.addEventListener("click", async () => {
      try {
        if (media.url.startsWith("blob:")) {
          const response = await fetch(media.url);
          const blob = await response.blob();
          const file = new File([blob], media.filename, { type: media.mimeType || blob.type });
          if (navigator.canShare?.({ files: [file] }) && navigator.share) {
            await navigator.share({ title: "VEXORA generated media", files: [file] });
          } else {
            toast("Is browser mein file sharing available nahi. Pehle media download karein.");
          }
        } else if (navigator.share) {
          await navigator.share({ title: "VEXORA generated media", url: media.url });
        } else {
          await navigator.clipboard.writeText(media.url);
          toast("Media link copied.");
        }
      } catch { toast("Sharing was cancelled or is unavailable."); }
    });
    host.append(preview, download, share);
    if (media.provider) { const meta = document.createElement("small"); meta.className = "sidebar-note"; meta.textContent = "Generated by " + media.provider + " · " + (media.model || ""); host.append(meta); }
    await memory.saveMedia(media.url, media.kind);
    await syncContinuitySession();
  } catch (error) { toast(`Media generation failed: ${error.message}`); }
  finally { button.disabled = false; button.textContent = "Generate media"; }
});
$("note-form").addEventListener("submit", async event => {
  event.preventDefault();
  const saved = await memory.saveNote($("note-input").value);
  if (!saved) return toast("Note could not be saved. Check browser storage permissions.");
  $("note-input").value = "";
  await renderNotes();
  toast("Note saved on this device.");
});
async function renderNotes() {
  const notes = await memory.notes();
  const list = $("notes-list");
  list.replaceChildren(...notes.map(note => {
    const li = document.createElement("li");
    const content = document.createElement("span");
    content.textContent = note.content;
    const date = document.createElement("small");
    date.textContent = new Date(note.updatedAt).toLocaleString();
    li.append(content, date);
    return li;
  }));
}
async function showMedia(title, acquire) {
  try {
    stopMedia(activeStream);
    activeStream = await acquire();
    $("media-title").textContent = title;
    $("media-preview").srcObject = activeStream;
    $("media-help").textContent = "Media stays in this browser session. Close this panel to stop the tracks.";
    $("media-dialog").showModal();
    activeStream.getVideoTracks().forEach(track => track.addEventListener("ended", closeMedia, { once: true }));
  } catch (error) { toast(error.message || "Media permission was not granted."); }
}
function closeMedia() {
  stopMedia(activeStream);
  activeStream = null;
  $("media-preview").srcObject = null;
  if ($("media-dialog").open) $("media-dialog").close();
}
$("camera-button").addEventListener("click", () => showMedia("Live camera", () => openCamera()));
$("screen-button").addEventListener("click", () => showMedia("Screen sharing", () => shareScreen()));
$("close-media").addEventListener("click", closeMedia);
$("media-dialog").addEventListener("close", () => { stopMedia(activeStream); activeStream = null; $("media-preview").srcObject = null; });
$("voice-button").addEventListener("click", () => {
  const Recognition = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!Recognition) return toast("Voice input is not supported here. Please type your message.");
  if (recognition) { recognition.stop(); recognition = null; return; }
  recognition = new Recognition();
  recognition.lang = navigator.language || "en-US";
  recognition.interimResults = false;
  recognition.onresult = event => { $("message-input").value = event.results[0][0].transcript; $("chat-form").requestSubmit(); };
  recognition.onerror = () => toast("Voice input stopped. You can type instead.");
  recognition.onend = () => { recognition = null; };
  recognition.start();
  toast("Listening…");
});
window.addEventListener("beforeinstallprompt", event => {
  event.preventDefault();
  installPrompt = event;
  $("install-button").hidden = false;
});
$("install-button").addEventListener("click", async () => {
  if (!installPrompt) return toast("On iPhone: use Safari Share → Add to Home Screen.");
  installPrompt.prompt();
  await installPrompt.userChoice;
  installPrompt = null;
  $("install-button").hidden = true;
});
function applyProtectedRoute() {
  const shell = document.querySelector(".app-shell");
  const gate = $("auth-gate");
  const signedIn = Boolean(verifiedAuthUser?.id || offlineCachedUser?.id);
  if (!signedIn) {
    shell.hidden = true;
    gate.hidden = false;
    if (location.hash !== "#/login") history.replaceState(null, "", "#/login");
    return;
  }
  gate.hidden = true;
  shell.hidden = false;
  if (location.hash === "#/login" || !location.hash) history.replaceState(null, "", "#/app");
}

async function refreshAuthUI() {
  const session = await authClient?.getSession();
  verifiedAuthUser = null;
  offlineCachedUser = null;
  let verificationError = null;
  if (session?.access_token) {
    try {
      // Validate the bearer token with Supabase Auth; cached session.user is local-only fallback.
      verifiedAuthUser = await authClient.user();
    } catch (error) {
      verificationError = error;
      if (error?.status === 401 || error?.status === 403) authClient.clearSession();
      else offlineCachedUser = session.user ?? null;
    }
  }
  const localUser = verifiedAuthUser ?? offlineCachedUser;
  memory.setOwner(localUser?.id ?? null);
  const signedIn = Boolean(localUser?.id);
  $("auth-summary").textContent = signedIn ? (localUser.email || "Account") : "Sign in";
  $("auth-email").hidden = signedIn;
  $("auth-password").hidden = signedIn;
  $("sign-in").hidden = signedIn;
  $("sign-up").hidden = signedIn;
  $("sign-out").hidden = !signedIn;
  $("auth-help").textContent = verifiedAuthUser
    ? "Cloud AI and private cross-device memory are enabled."
    : offlineCachedUser
      ? "Offline cached session. Local assistant and private on-device memory remain available; cloud services wait for reconnection."
      : "Sign in to enable cloud AI and cross-device memory.";
  $("connection-status").textContent = verifiedAuthUser
    ? (navigator.onLine ? "Supabase connected · online" : "Offline · local memory available")
    : offlineCachedUser
      ? "Offline cached session · local-only mode"
      : (navigator.onLine ? "Online · sign-in required" : "Offline · sign-in required");
  const gateStatus = $("auth-gate-status");
  if (!authClient) gateStatus.textContent = "Supabase configuration is missing. Contact the app administrator.";
  else if (offlineCachedUser) gateStatus.textContent = "Offline session available. Local assistant and memory are ready; reconnect to verify cloud access.";
  else if (verificationError) gateStatus.textContent = "Could not verify your session with Supabase. Check your connection and try again.";
  else gateStatus.textContent = "Your session is checked securely before the app opens.";
  applyProtectedRoute();
}
$("auth-gate-form").addEventListener("submit", async event => {
  event.preventDefault();
  const button = $("auth-gate-sign-in");
  button.disabled = true;
  $("auth-gate-sign-up").disabled = true;
  $("auth-gate-status").textContent = "Checking your credentials…";
  try {
    if (!authClient) throw new Error("Supabase configuration is missing.");
    await authClient.signIn($("auth-gate-email").value.trim(), $("auth-gate-password").value);
    $("auth-gate-password").value = "";
    await refreshAuthUI();
    if (!verifiedAuthUser && !offlineCachedUser) throw new Error("Supabase could not verify this account. Reconnect and try again.");
    await refreshContinuityUI();
    if (verifiedAuthUser) await loadAiSettings();
    $("auth-gate-status").textContent = verifiedAuthUser ? "Signed in successfully." : "Offline session available. Local mode is ready.";
    toast("VEXORA account signed in.");
  } catch (error) {
    $("auth-gate-status").textContent = error.message || "Sign in failed.";
  } finally {
    button.disabled = false;
    $("auth-gate-sign-up").disabled = false;
  }
});
$("auth-gate-sign-up").addEventListener("click", async () => {
  if (!authClient) return $("auth-gate-status").textContent = "Supabase configuration is missing.";
  const button = $("auth-gate-sign-up");
  button.disabled = true;
  $("auth-gate-sign-in").disabled = true;
  $("auth-gate-status").textContent = "Creating your account…";
  try {
    const result = await authClient.signUp($("auth-gate-email").value.trim(), $("auth-gate-password").value);
    if (result.access_token) {
      $("auth-gate-password").value = "";
      await refreshAuthUI();
      if (!verifiedAuthUser && !offlineCachedUser) throw new Error("Account created, but the session could not be verified. Please sign in.");
      await refreshContinuityUI();
      if (verifiedAuthUser) await loadAiSettings();
      $("auth-gate-status").textContent = verifiedAuthUser ? "Account created and signed in." : "Account created. Offline local mode is ready.";
      toast("VEXORA account created.");
    } else {
      $("auth-gate-status").textContent = "Account created. Check your email to confirm it, then sign in.";
    }
  } catch (error) {
    $("auth-gate-status").textContent = error.message || "Account creation failed.";
  } finally {
    button.disabled = false;
    $("auth-gate-sign-in").disabled = false;
  }
});

$("auth-form").addEventListener("submit", event => { event.preventDefault(); $("sign-in").click(); });
window.addEventListener("hashchange", applyProtectedRoute);
$("sign-in").addEventListener("click", async () => {
  if (!authClient) return toast("Supabase configuration is missing.");
  const email = $("auth-email").value.trim(), password = $("auth-password").value;
  try { await authClient.signIn(email, password); $("auth-password").value = ""; $("auth-menu").open = false; await refreshAuthUI(); await refreshContinuityUI(); if (verifiedAuthUser) await loadAiSettings(); else renderAiProviderOptions(); toast("VEXORA account signed in."); }
  catch (error) { toast("Sign in failed: " + error.message); }
});
$("sign-up").addEventListener("click", async () => {
  if (!authClient) return toast("Supabase configuration is missing.");
  const email = $("auth-email").value.trim(), password = $("auth-password").value;
  if (password.length < 8) return toast("Use a password with at least 8 characters.");
  try {
    const result = await authClient.signUp(email, password);
    if (result.access_token) { $("auth-password").value = ""; $("auth-menu").open = false; toast("VEXORA account created."); }
    else toast("Account created. Check your email to confirm, then sign in.");
    await refreshAuthUI();
    if (verifiedAuthUser) await loadAiSettings(); else renderAiProviderOptions();
  } catch (error) { toast("Sign up failed: " + error.message); }
});
$("sign-out").addEventListener("click", async () => {
  try { await authClient?.signOut(); await refreshAuthUI(); await refreshContinuityUI(); toast("Signed out. Local memory ab is account ke saath alag rahegi."); }
  catch (error) { toast("Sign out failed: " + error.message); }
});
window.addEventListener("online", async () => { renderCapabilities(); try { const sent = await continuityClient?.flushOfflineQueue(); if (sent) toast(sent + " offline Drop(s) sent."); await refreshContinuityInbox(); } catch (error) { toast("Offline Drop replay pending: " + error.message); } });
window.addEventListener("offline", renderCapabilities);
window.addEventListener("keydown", event => {
  if ((event.ctrlKey || event.metaKey) && event.key === "/") { event.preventDefault(); $("message-input").focus(); }
  if (event.key === "Escape" && $("media-dialog").open) closeMedia();
});
if ("serviceWorker" in navigator && (location.protocol === "https:" || location.hostname === "localhost")) {
  navigator.serviceWorker.register("./sw.js").catch(error => console.warn("PWA offline shell unavailable:", error));
}
async function bootstrap() {
  await refreshAuthUI();
  if (!verifiedAuthUser && !offlineCachedUser) {
    renderCapabilities();
    return;
  }
  if (verifiedAuthUser) await loadAiSettings();
  else renderAiProviderOptions();
  await refreshContinuityUI();
  const preferences = await memory.preferences();
  if (preferences.mood) persona.setMood(preferences.mood);
  const history = await memory.messages(50);
  for (const message of history) await addMessage(message.role, message.content, false);
  if (continuityClient && (await authClient?.getSession())) {
    try {
      const remote = await continuityClient.latestSessionState();
      if (remote) {
        const records = await memory.list();
        const knownIds = new Set(records.map(item => item.id));
        for (const message of remote.messages ?? []) {
          if (message?.id && !knownIds.has(message.id) && ["user", "assistant"].includes(message.role)) {
            await memory.put({ id: message.id, kind: "message", role: message.role, content: message.content, updatedAt: Date.parse(message.created_at) || Date.now(), deletedAt: null, synced: true });
            await addMessage(message.role, message.content, false);
          }
        }
        for (const media of remote.media_history ?? []) {
          if (media?.id && !knownIds.has(media.id) && String(media.url ?? "").startsWith("https://")) {
            await memory.put({ id: media.id, kind: "media", mediaKind: media.kind ?? "media", url: media.url, updatedAt: Date.parse(media.created_at) || Date.now(), deletedAt: null, synced: true });
          }
        }
        const moodRecord = records.find(item => item.id === "preference-mood");
        if (remote.mood && Date.parse(remote.updated_at) > (moodRecord?.updatedAt ?? 0)) persona.setMood(remote.mood);
      }
    } catch (error) { console.warn("Could not restore shared session:", error.message); }
  }
  renderCapabilities();
  await renderNotes();
  await syncContinuitySession();
}
bootstrap();

