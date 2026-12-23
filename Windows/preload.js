// Exposes a few safe functions to the page (print, share helpers) through the main process.
const { contextBridge, ipcRenderer } = require("electron");
contextBridge.exposeInMainWorld("desk", {
  print: (payload) => ipcRenderer.invoke("print-html", payload),
  pdfData: (payload) => ipcRenderer.invoke("print-pdf-data", payload),
  open: (url) => ipcRenderer.invoke("open-external", url),
  copyText: (text) => ipcRenderer.invoke("copy-text", text),
  copyImage: (b64png) => ipcRenderer.invoke("copy-image", b64png),
  saveFile: (payload) => ipcRenderer.invoke("save-file", payload)
});
