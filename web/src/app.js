import { detectPlatform, capabilityGuidance } from "./core/platform.js";
import { MoodPersonaEngine } from "./core/persona.js";
import { parseCommand, dispatchCommand } from "./core/commands.js";
import { BrowserMemoryStore, syncStore } from "./core/storage.js";
import { AssistantApiClient, MediaGenerationClient, HttpMemorySyncAdapter } from "./core/providers.js";
import { openCamera, shareScreen, stopMedia } from "./core/media.js";

const $ = id => document.getElementById(id);
const persona = new MoodPersonaEngine();
const memory = new BrowserMemoryStore();
const config = window.VEXORA_CONFIG ?? {};
const tokenProvider = typeof config.getSessionToken === "function" ? config.getSessionToken : undefined;
const assistantClient = config.assistantEndpoint ? new AssistantApiClient({ endpoint: config.assistantEndpoint, tokenProvider }) : null;
const mediaClient = config.mediaGenerationEndpoint ? new MediaGenerationClient({ endpoint: config.mediaGenerationEndpoint, tokenProvider }) : null;
const syncAdapter = config.memorySyncEndpoint ? new HttpMemorySyncAdapter({ endpoint: config.memorySyncEndpoint, tokenProvider }) : null;
const capabilities = detectPlatform();
let activeStream = null;
let installPrompt = null;
let recognition = null;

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
  if (persist) await memory.saveMessage(role, text);
}
function speak(text) {
  if (!capabilities.speechOutput) return;
  const utterance = new SpeechSynthesisUtterance(text);
  utterance.rate = 1;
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
  $("connection-status").textContent = navigator.onLine ? "Online · local-first" : "Offline · local mode";
  for (const hint of capabilityGuidance(capabilities)) console.info(hint);
}
async function handleMessage(raw) {
  const command = parseCommand(raw);
  const reply = dispatchCommand(command, persona);
  if (!reply) return;
  await addMessage("assistant", reply);
  await memory.savePreference("mood", persona.mood);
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
$("sync-memory").addEventListener("click", async () => {\n  if (!syncAdapter) return toast("Cloud sync is not configured. Local memory remains available.");\n  try { await syncStore(memory, syncAdapter); await renderNotes(); toast("Memory sync completed."); }\n  catch (error) { toast(`Memory sync failed: ${error.message}`); }\n});\n$("media-form").addEventListener("submit", async event => {\n  event.preventDefault();\n  if (!mediaClient) return toast("Media generation backend is not configured yet.");\n  const button = $("generate-media");\n  button.disabled = true; button.textContent = "Generating…";\n  try {\n    const media = await mediaClient.generate({ kind: $("media-kind").value, prompt: $("media-prompt").value });\n    const host = $("generated-media"); host.replaceChildren();\n    const preview = document.createElement(media.kind === "image" ? "img" : media.kind === "video" ? "video" : "audio");\n    preview.src = media.url; preview.controls = media.kind !== "image"; preview.alt = media.kind === "image" ? "Generated VEXORA media" : "";\n    if (media.kind === "video") preview.playsInline = true;\n    const download = document.createElement("a"); download.href = media.url; download.download = media.filename; download.textContent = "Download media"; download.rel = "noopener";\n    const share = document.createElement("button"); share.type = "button"; share.className = "quiet-button"; share.textContent = "Share";\n    share.addEventListener("click", async () => { try { if (navigator.share) await navigator.share({ title: "VEXORA generated media", url: media.url }); else { await navigator.clipboard.writeText(media.url); toast("Media link copied."); } } catch { toast("Sharing was cancelled or is unavailable."); } });\n    host.append(preview, download, share);\n  } catch (error) { toast(`Media generation failed: ${error.message}`); }\n  finally { button.disabled = false; button.textContent = "Generate media"; }\n});\n$("note-form").addEventListener("submit", async event => {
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
window.addEventListener("online", renderCapabilities);
window.addEventListener("offline", renderCapabilities);
window.addEventListener("keydown", event => {
  if ((event.ctrlKey || event.metaKey) && event.key === "/") { event.preventDefault(); $("message-input").focus(); }
  if (event.key === "Escape" && $("media-dialog").open) closeMedia();
});
if ("serviceWorker" in navigator && (location.protocol === "https:" || location.hostname === "localhost")) {
  navigator.serviceWorker.register("./sw.js").catch(error => console.warn("PWA offline shell unavailable:", error));
}
async function bootstrap() {
  const preferences = await memory.preferences();
  if (preferences.mood) persona.setMood(preferences.mood);
  const history = await memory.messages();
  for (const message of history) await addMessage(message.role, message.content, false);
  renderCapabilities();
  await renderNotes();
}
bootstrap();
