const { app, BrowserWindow, dialog, shell, session } = require("electron");
const path = require("node:path");
const { pathToFileURL } = require("node:url");

const isExternal = (value) => {
  try {
    const url = new URL(value);
    return url.protocol === "https:" || url.protocol === "mailto:";
  } catch {
    return false;
  }
};

function createWindow() {
  const window = new BrowserWindow({
    width: 1440,
    height: 920,
    minWidth: 760,
    minHeight: 600,
    title: "VEXORA AI",
    backgroundColor: "#080D18",
    show: false,
    webPreferences: {
      preload: path.join(__dirname, "preload.cjs"),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      webSecurity: true
    }
  });

  window.once("ready-to-show", () => window.show());
  window.webContents.setWindowOpenHandler(({ url }) => {
    if (isExternal(url)) void shell.openExternal(url);
    return { action: "deny" };
  });
  const webEntry = path.resolve(__dirname, "..", "web", "index.html");
  const trustedEntry = pathToFileURL(webEntry).href;
  window.webContents.on("will-navigate", (event, url) => {
    if (url === trustedEntry || url.startsWith(trustedEntry + "#")) return;
    event.preventDefault();
    if (isExternal(url)) void shell.openExternal(url);
  });
  void window.loadFile(webEntry);
}

app.whenReady().then(() => {
  session.defaultSession.setPermissionRequestHandler(async (webContents, permission, callback) => {
    if (permission !== "media") {
      callback(false);
      return;
    }
    const owner = BrowserWindow.fromWebContents(webContents);
    if (!owner) {
      callback(false);
      return;
    }
    const choice = await dialog.showMessageBox(owner, {
      type: "question",
      title: "VEXORA device permission",
      message: "Allow VEXORA AI to use this device's camera or microphone?",
      detail: "Only allow this when you started a voice or camera feature. You can deny access and continue using chat.",
      buttons: ["Allow", "Deny"],
      defaultId: 1,
      cancelId: 1,
      noLink: true
    });
    callback(choice.response === 0);
  });
  createWindow();
  app.on("activate", () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow();
  });
});

app.on("window-all-closed", () => {
  if (process.platform !== "darwin") app.quit();
});
