// Copies the offline OCR files (Tesseract.js) into www/ocr after "npm install".
// If something is missing the build still succeeds; the app then offers manual entry only.
const fs = require("fs"), path = require("path");
const nm = path.join(__dirname, "node_modules");
const out = path.join(__dirname, "www", "ocr");
fs.mkdirSync(out, { recursive: true });
function copy(src, name) {
  try { fs.copyFileSync(src, path.join(out, name || path.basename(src))); console.log("OCR file copied:", name || path.basename(src)); }
  catch (e) { console.log("OCR file missing:", src); }
}
copy(path.join(nm, "tesseract.js", "dist", "tesseract.min.js"));
copy(path.join(nm, "tesseract.js", "dist", "worker.min.js"));
try {
  fs.readdirSync(path.join(nm, "tesseract.js-core"))
    .filter((f) => /^tesseract-core.*\.(js|wasm)$/.test(f))
    .forEach((f) => copy(path.join(nm, "tesseract.js-core", f)));
} catch (e) { console.log("tesseract.js-core not found"); }
function find(dir, list) {
  let r = [];
  try {
    for (const f of fs.readdirSync(dir)) {
      const p = path.join(dir, f), s = fs.statSync(p);
      if (s.isDirectory()) r = r.concat(find(p));
      else if (f === "eng.traineddata.gz") r.push(p);
    }
  } catch (e) {}
  return r;
}
const langs = find(path.join(nm, "@tesseract.js-data", "eng"));
const pick = langs.find((p) => /best_int/.test(p)) || langs.find((p) => /4\.0\.0[\\/]/.test(p)) || langs[0];
if (pick) copy(pick, "eng.traineddata.gz"); else console.log("English language data not found");
