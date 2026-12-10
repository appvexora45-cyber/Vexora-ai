export function detectPlatform(env = globalThis) {
  const ua = env.navigator?.userAgent ?? "";
  const platform = env.navigator?.platform ?? "";
  const touchMac = platform === "MacIntel" && (env.navigator?.maxTouchPoints ?? 0) > 1;
  const isIOS = /iPad|iPhone|iPod/i.test(ua) || touchMac;
  const isAndroid = /Android/i.test(ua);
  const isDesktop = !isIOS && !isAndroid && !/Mobile/i.test(ua);
  const media = env.navigator?.mediaDevices;
  const SpeechRecognition = env.SpeechRecognition || env.webkitSpeechRecognition;
  return Object.freeze({
    kind: isIOS ? "ios" : isAndroid ? "android-browser" : isDesktop ? "desktop-browser" : "mobile-browser",
    isIOS, isAndroid, isDesktop,
    isPwa: env.matchMedia?.("(display-mode: standalone)")?.matches === true || env.navigator?.standalone === true,
    camera: typeof media?.getUserMedia === "function",
    screenShare: typeof media?.getDisplayMedia === "function",
    speechInput: typeof SpeechRecognition === "function",
    speechOutput: typeof env.speechSynthesis?.speak === "function",
    nativeAccessibility: false
  });
}

export function capabilityGuidance(capabilities) {
  const messages = [];
  if (capabilities.nativeAccessibility === false) messages.push("Screen tapping and Android Accessibility automation require the native Android app.");
  if (!capabilities.camera) messages.push("Camera capture is not supported by this browser or context.");
  if (!capabilities.screenShare) messages.push("Screen sharing is unavailable on this device/browser; use a supported desktop browser or native app.");
  if (!capabilities.speechInput) messages.push("Voice input is unavailable; typing remains available.");
  return messages;
}
