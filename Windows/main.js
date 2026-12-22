// Busbar Search - desktop shell (Windows). Everything is bundled: no internet needed.
const { app, BrowserWindow, protocol, net, shell, Menu, ipcMain, dialog, clipboard, nativeImage } = require("electron");
const path = require("path");
const fs = require("fs");
const os = require("os");
const { pathToFileURL } = require("url");

protocol.registerSchemesAsPrivileged([
  { scheme: "app", privileges: { standard: true, secure: true, supportFetchAPI: true, corsEnabled: true, stream: true } }
]);

const WWW = path.join(__dirname, "www");

// Sharing helpers (Windows): open Telegram / WhatsApp / mail links, copy text or an image, save a file.
ipcMain.handle("open-external", async (e, url) => {
  const u = String(url || "");
  if (!/^(https:\/\/|mailto:|tg:|whatsapp:)/i.test(u)) return { ok: false, why: "blocked" };
  try { await shell.openExternal(u); return { ok: true }; } catch (err) { return { ok: false, why: String((err && err.message) || err) }; }
});
ipcMain.handle("copy-text", async (e, text) => { clipboard.writeText(String(text || "")); return { ok: true }; });
ipcMain.handle("copy-image", async (e, b64png) => {
  const img = nativeImage.createFromBuffer(Buffer.from(String(b64png || ""), "base64"));
  if (img.isEmpty()) return { ok: false, why: "empty image" };
  clipboard.writeImage(img);
  return { ok: true };
});
ipcMain.handle("save-file", async (e, p) => {
  try {
    const name = String((p && p.name) || "file").replace(/[\\/:*?"<>|]+/g, "_");
    const r = await dialog.showSaveDialog(BrowserWindow.fromWebContents(e.sender), { defaultPath: name });
    if (r.canceled || !r.filePath) return { ok: false, why: "cancelled" };
    fs.writeFileSync(r.filePath, Buffer.from(String((p && p.data) || ""), "base64"));
    shell.showItemInFolder(r.filePath);
    return { ok: true, where: r.filePath };
  } catch (err) { return { ok: false, why: String((err && err.message) || err) }; }
});

// Printing: the page sends a complete HTML document; it is rendered in a hidden window so nothing can
// clear it too early. mode: "print" or "open" (PDF saved in Documents\\Busbar Search\\Printouts and opened in the default PDF program, press Ctrl+P there)
// or "save" (choose where to save the PDF).
ipcMain.handle("print-html", async (e, p) => {
  const tmpHtml = path.join(os.tmpdir(), "busbar-print-" + Date.now() + ".html");
  let w = null;
  try {
    fs.writeFileSync(tmpHtml, String(p.html || ""), "utf8");
    w = new BrowserWindow({ show: false, webPreferences: { sandbox: true, contextIsolation: true, javascript: false } });
    await w.loadFile(tmpHtml);
    await new Promise((r) => setTimeout(r, 400)); // let the hidden window finish painting before printing
    const pdf = await w.webContents.printToPDF({ printBackground: true, landscape: !!p.land, pageSize: "A4", preferCSSPageSize: true });
    const name = (String(p.title || "Busbar").replace(/[^A-Za-z0-9._-]+/g, "_").replace(/^_+|_+$/g, "").slice(0, 40) || "Busbar") + ".pdf";
    if (p.mode === "save") {
      const r = await dialog.showSaveDialog(BrowserWindow.fromWebContents(e.sender), { defaultPath: name, filters: [{ name: "PDF", extensions: ["pdf"] }] });
      if (r.canceled || !r.filePath) return { ok: false, why: "cancelled" };
      fs.writeFileSync(r.filePath, pdf);
      return { ok: true, where: r.filePath };
    }
    // "Print" = save the page as a PDF in Documents\\Busbar Search\\Printouts and open it in the PDF program of Windows,
    // where Ctrl+P prints (Windows printers accept a PDF from any program, but refuse a print job sent by this window).
    let dir = path.join(os.tmpdir(), "BusbarSearch");
    try { dir = path.join(app.getPath("documents"), "Busbar Search", "Printouts"); fs.mkdirSync(dir, { recursive: true }); }
    catch (x) { dir = path.join(os.tmpdir(), "BusbarSearch"); try { fs.mkdirSync(dir, { recursive: true }); } catch (y) {} }
    const stamp = new Date().toISOString().replace(/[:T]/g, "-").slice(0, 16);
    const out = path.join(dir, name.replace(/\.pdf$/i, "") + "_" + stamp + ".pdf");
    fs.writeFileSync(out, pdf);
    const err = await shell.openPath(out); // empty string = opened by the default PDF program
    if (!err) return { ok: true, where: out };
    // No PDF program is associated: show it in our own window instead (Chromium PDF viewer), and select the file in Explorer.
    let v = null;
    try {
      v = new BrowserWindow({ width: 1000, height: 820, title: name, autoHideMenuBar: true, backgroundColor: "#ffffff", parent: BrowserWindow.fromWebContents(e.sender) || undefined, webPreferences: { sandbox: true, contextIsolation: true, plugins: true } });
      v.setMenuBarVisibility(false);
      await v.loadURL(pathToFileURL(out).toString());
    } catch (x) { /* ERR_ABORTED is normal for a PDF; the window is showing it */ }
    try { shell.showItemInFolder(out); } catch (x) {}
    return { ok: true, where: out };
  } catch (err) {
    return { ok: false, why: String((err && err.message) || err) };
  } finally {
    try { if (w && !w.isDestroyed()) w.destroy(); } catch (x) {}
    try { fs.unlinkSync(tmpHtml); } catch (x) {}
  }
});


// Print preview: the same hidden-window rendering as printing, returned as PDF data so the page can show the pages.
ipcMain.handle("print-pdf-data", async (e, p) => {
  const tmpHtml = path.join(os.tmpdir(), "busbar-prev-" + Date.now() + ".html");
  let w = null;
  try {
    fs.writeFileSync(tmpHtml, String(p.html || ""), "utf8");
    w = new BrowserWindow({ show: false, webPreferences: { sandbox: true, contextIsolation: true, javascript: false } });
    await w.loadFile(tmpHtml);
    await new Promise((r) => setTimeout(r, 400));
    const pdf = await w.webContents.printToPDF({ printBackground: true, landscape: !!p.land, pageSize: "A4", preferCSSPageSize: true });
    return { ok: true, pdf: Buffer.from(pdf).toString("base64") };
  } catch (err) {
    return { ok: false, why: String((err && err.message) || err) };
  } finally {
    try { if (w && !w.isDestroyed()) w.destroy(); } catch (x) {}
    try { fs.unlinkSync(tmpHtml); } catch (x) {}
  }
});


try { app.setAppUserModelId("com.busbar.search"); } catch (e) {}
function createWindow() {
  Menu.setApplicationMenu(null);
  const win = new BrowserWindow({
    width: 1280, height: 820, minWidth: 420, minHeight: 600,
    backgroundColor: "#F5F6F8", autoHideMenuBar: true, title: "Busbar Search",
    icon: path.join(__dirname, "www", "icon-512.png"),
    webPreferences: { contextIsolation: true, nodeIntegration: false, sandbox: true, preload: path.join(__dirname, "preload.js") }
  });
  win.loadURL("app://busbar/index.html");
  // Electron/Windows: keep keyboard focus inside the page (fixes inputs that stop accepting text)
  win.on("focus", () => { try { win.webContents.focus(); } catch (e) {} });
  win.webContents.on("did-finish-load", () => { try { win.webContents.focus(); } catch (e) {} });
  win.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https?:/i.test(url)) shell.openExternal(url);
    return { action: "deny" };
  });
}

const lock = app.requestSingleInstanceLock();
if (!lock) {
  app.quit();
} else {
  app.on("second-instance", () => {
    const w = BrowserWindow.getAllWindows()[0];
    if (w) { if (w.isMinimized()) w.restore(); w.focus(); }
  });
  app.whenReady().then(() => {
    protocol.handle("app", (req) => {
      const u = new URL(req.url);
      let p = decodeURIComponent(u.pathname);
      if (p === "/" || p === "") p = "/index.html";
      const file = path.normalize(path.join(WWW, p));
      if (!file.startsWith(WWW)) return new Response("Forbidden", { status: 403 });
      return net.fetch(pathToFileURL(file).toString());
    });
    createWindow();
    app.on("activate", () => { if (BrowserWindow.getAllWindows().length === 0) createWindow(); });
  });
  app.on("window-all-closed", () => { if (process.platform !== "darwin") app.quit(); });
}
