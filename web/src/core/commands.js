export function parseCommand(input) {
  const raw = String(input ?? "").trim();
  if (!raw) return { type: "empty" };
  const mood = raw.match(/^(?:set\s+)?mood\s+(?:to\s+)?(jarvis|calm|empathetic|playful|entertainment)$/i);
  if (mood) return { type: "set_mood", mood: mood[1].toUpperCase() };
  if (/^(tell me a joke|joke|funny|mazak|mazaq)$/i.test(raw)) return { type: "joke" };
  if (/^(?:suggest|recommend)(?:\\s+me)?\\s+(?:some\\s+)?(?:music|songs?)(?:\\b.*)?$|^(music|song) suggestion$/i.test(raw)) return { type: "music" };
  if (/^(help|what can you do)$/i.test(raw)) return { type: "help" };
  return { type: "chat", text: raw };
}

export function dispatchCommand(command, persona) {
  switch (command.type) {
    case "empty": return "";
    case "set_mood":
      return persona.setMood(command.mood) ? `Mood set to ${persona.mood}.` : "I could not recognize that mood.";
    case "joke": return persona.joke();
    case "music": return persona.songSuggestion();
    case "help": return "I can chat, change persona, tell jokes, suggest music, save local notes, speak replies, and use browser-approved camera or screen sharing. Native Android actions stay in the Android app.";
    default: return persona.reply(command.text);
  }
}
