import test from "node:test";
import assert from "node:assert/strict";
import { detectPlatform, capabilityGuidance } from "../src/core/platform.js";
import { MoodPersonaEngine, MOODS } from "../src/core/persona.js";
import { parseCommand, dispatchCommand } from "../src/core/commands.js";
import { mergeRecords } from "../src/core/storage.js";

test("detects iPadOS touch Macs as iOS and reports browser-only accessibility", () => {
  const result = detectPlatform({ navigator: { userAgent: "Mozilla/5.0", platform: "MacIntel", maxTouchPoints: 5 } });
  assert.equal(result.kind, "ios");
  assert.equal(result.nativeAccessibility, false);
  assert.ok(capabilityGuidance(result).some(item => item.includes("native Android")));
});

test("detects Android browser capabilities without assuming native actions", () => {
  const result = detectPlatform({ navigator: { userAgent: "Android Mobile", mediaDevices: { getUserMedia() {} } } });
  assert.equal(result.kind, "android-browser");
  assert.equal(result.camera, true);
  assert.equal(result.nativeAccessibility, false);
});

test("persona accepts supported moods and detects empathetic and playful intent", () => {
  const persona = new MoodPersonaEngine();
  assert.equal(MOODS.length, 5);
  assert.equal(persona.detectMood("I feel sad and lonely"), "EMPATHETIC");
  assert.equal(persona.detectMood("tell me a joke"), "PLAYFUL");
  assert.equal(persona.setMood("jarvis"), true);
  assert.equal(persona.setMood("unknown"), false);
});

test("command parser and dispatcher route explicit mood, joke and help commands", () => {
  const persona = new MoodPersonaEngine();
  assert.deepEqual(parseCommand("set mood to calm"), { type: "set_mood", mood: "CALM" });
  assert.match(dispatchCommand(parseCommand("tell me a joke"), persona), /chai|Wi-Fi|Programmer/);
  assert.match(dispatchCommand(parseCommand("help"), persona), /native Android/);
});

test("sync merge uses latest update and preserves independent records", () => {
  const merged = mergeRecords(
    [{ id: "a", content: "old", updatedAt: 1 }, { id: "b", content: "keep", updatedAt: 2 }],
    [{ id: "a", content: "new", updatedAt: 3 }, { id: "c", content: "remote", updatedAt: 1 }]
  );
  assert.equal(merged.length, 3);
  assert.equal(merged.find(item => item.id === "a").content, "new");
});
