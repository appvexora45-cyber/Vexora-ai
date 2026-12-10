const JOKES = [
  "Computer ne chai kyun nahi pi? Uska system already garam tha!",
  "Wi-Fi udaas kyun tha? Uska connection toot gaya tha.",
  "Programmer ne thandi chai kyun pi? Kyun ke us mein Java tha!"
];
const SONGS = [
  "Relax ke liye halka instrumental ya nature sounds try karein.",
  "Energy chahiye to upbeat pop ya instrumental playlist sun sakte hain.",
  "Aaj soft acoustic playlist aapke mood ke saath achhi rahegi."
];

export const MOODS = Object.freeze(["JARVIS", "CALM", "EMPATHETIC", "PLAYFUL", "ENTERTAINMENT"]);

export class MoodPersonaEngine {
  constructor(initial = "JARVIS") {
    this.mood = MOODS.includes(initial) ? initial : "JARVIS";
    this.jokeIndex = 0;
    this.songIndex = 0;
  }
  setMood(value) {
    const normalized = String(value).trim().toUpperCase().replace(/[ -]+/g, "_");
    if (!MOODS.includes(normalized)) return false;
    this.mood = normalized;
    return true;
  }
  detectMood(text) {
    const value = String(text).toLocaleLowerCase();
    if (["sad", "upset", "pareshan", "udaas", "lonely", "tanha", "اداس"].some(x => value.includes(x))) this.mood = "EMPATHETIC";
    else if (["joke", "funny", "mazaq", "mazak", "haha", "lol"].some(x => value.includes(x))) this.mood = "PLAYFUL";
    else if (["calm", "relax", "sukoon", "stress", "سکون"].some(x => value.includes(x))) this.mood = "CALM";
    else if (["song", "music", "movie", "gaana", "گانا"].some(x => value.includes(x))) this.mood = "ENTERTAINMENT";
    return this.mood;
  }
  joke() { const value = JOKES[this.jokeIndex % JOKES.length]; this.jokeIndex += 1; return value; }
  songSuggestion() { const value = SONGS[this.songIndex % SONGS.length]; this.songIndex += 1; return value; }
  reply(text) {
    this.detectMood(text);
    switch (this.mood) {
      case "PLAYFUL": return this.joke();
      case "ENTERTAINMENT": return this.songSuggestion();
      case "CALM": return "Aahista se karte hain. Ek waqt mein ek qadam.";
      case "EMPATHETIC": return "Aapki baat aham hai. Main sun raha hoon; aap araam se batayein.";
      default: return "Ji, command receive ho gayi. Main aapka agla qadam tayyar karta hoon.";
    }
  }
}
