export async function openCamera(env = globalThis.navigator) {
  if (!env?.mediaDevices?.getUserMedia) throw new Error("Camera capture is not supported in this browser.");
  return env.mediaDevices.getUserMedia({ video: { facingMode: "user" }, audio: false });
}

export async function shareScreen(env = globalThis.navigator) {
  if (!env?.mediaDevices?.getDisplayMedia) throw new Error("Screen sharing is not supported in this browser or device.");
  return env.mediaDevices.getDisplayMedia({ video: true, audio: false });
}

export function stopMedia(stream) {
  for (const track of stream?.getTracks?.() ?? []) track.stop();
}
