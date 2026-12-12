const { contextBridge } = require("electron");

contextBridge.exposeInMainWorld("VEXORA_DESKTOP", Object.freeze({
  platform: process.platform,
  appName: "VEXORA AI"
}));
