#!/usr/bin/env node
/**
 * Splits a localization export (CSV from the `message` table) into one JSON file
 * per locale and module, served as static files from public/locales.
 *
 *   node scripts/build-locales.js <export.csv> [outDir]
 *
 * outDir defaults to public/locales. Output:
 *   <outDir>/manifest.json                { locales: { en_IN: { "rainmaker-pt": "en_IN/rainmaker-pt.json?v=1a2b3c4d" } } }
 *   <outDir>/<locale>/<module>.json        flat { "CODE": "message" }
 *
 * v is a hash of the file's content: an unchanged module keeps the same URL
 * (browsers keep their cached copy) and a changed one gets a new URL.
 *
 * When one code appears more than once in a module, the row kept is:
 *   1. tenant "pb" (state), then "default", then any city tenant;
 *   2. among rows of the same rank, the most recently modified.
 * Codes starting with "," (a broken import) and rows without a code or module are skipped.
 */
const fs = require("fs");
const path = require("path");
const crypto = require("crypto");

const [, , csvPath, outArg] = process.argv;
if (!csvPath) {
  console.error("Usage: node scripts/build-locales.js <export.csv> [outDir]");
  process.exit(1);
}
const outDir = path.resolve(outArg || path.join(__dirname, "..", "public", "locales"));
const STATE_TENANT = process.env.STATE_TENANT || "pb";

// RFC 4180 CSV parser: quoted fields, "" escapes, newlines inside quotes. Unquoted NULL -> null.
function* parseCsv(text) {
  let i = 0;
  const n = text.length;
  if (text.charCodeAt(0) === 0xfeff) i = 1;
  while (i < n) {
    const row = [];
    for (;;) {
      let value;
      if (text[i] === '"') {
        let j = ++i;
        let buf = "";
        for (;;) {
          const q = text.indexOf('"', j);
          if (q === -1) throw new Error("Unterminated quoted field");
          if (text[q + 1] === '"') {
            buf += text.slice(j, q + 1);
            j = q + 2;
          } else {
            buf += text.slice(j, q);
            i = q + 1;
            break;
          }
        }
        value = buf;
      } else {
        let j = i;
        while (j < n && text[j] !== "," && text[j] !== "\n" && text[j] !== "\r") j++;
        const raw = text.slice(i, j);
        value = raw === "NULL" ? null : raw;
        i = j;
      }
      row.push(value);
      if (text[i] === ",") {
        i++;
        continue;
      }
      if (text[i] === "\r") i++;
      if (text[i] === "\n") i++;
      break;
    }
    if (!(row.length === 1 && row[0] === "")) yield row;
  }
}

const normaliseLocale = (locale) => {
  const [lang, region = "IN"] = String(locale || "").trim().split("_");
  return `${lang.toLowerCase()}_${region.toUpperCase()}`;
};
const tenantRank = (tenant) => (tenant === STATE_TENANT ? 2 : tenant === "default" ? 1 : 0);
const safeName = (module) => module.replace(/[^A-Za-z0-9._-]/g, "_");

const rows = parseCsv(fs.readFileSync(csvPath, "utf8"));
const header = rows.next().value;
const col = (name) => {
  const idx = header.indexOf(name);
  if (idx === -1) throw new Error(`Column "${name}" not found in CSV header`);
  return idx;
};
const C = {
  locale: col("locale"),
  code: col("code"),
  message: col("message"),
  tenant: col("tenantid"),
  module: col("module"),
  created: col("createddate"),
  modified: col("lastmodifieddate"),
};

// locale -> module -> code -> { rank, ts, message }
const data = {};
let total = 0;
let skipped = 0;
for (const r of rows) {
  total++;
  const code = r[C.code];
  const module = r[C.module];
  if (!code || !module || code.startsWith(",")) {
    skipped++;
    continue;
  }
  const locale = normaliseLocale(r[C.locale]);
  const rank = tenantRank(r[C.tenant]);
  const ts = r[C.modified] || r[C.created] || "";
  const byCode = (((data[locale] = data[locale] || {})[module] = data[locale][module] || {}));
  const prev = byCode[code];
  if (!prev || rank > prev.rank || (rank === prev.rank && ts >= prev.ts)) {
    byCode[code] = { rank, ts, message: r[C.message] == null ? "" : r[C.message] };
  }
}

// Only ever wipe a folder this script generated.
if (fs.existsSync(outDir)) {
  if (!fs.existsSync(path.join(outDir, "manifest.json"))) {
    console.error(`${outDir} exists and has no manifest.json; refusing to overwrite it.`);
    process.exit(1);
  }
  fs.rmSync(outDir, { recursive: true, force: true });
}
fs.mkdirSync(outDir, { recursive: true });

const manifest = { generatedAt: new Date().toISOString(), locales: {} };
const report = [];
for (const locale of Object.keys(data).sort()) {
  fs.mkdirSync(path.join(outDir, locale), { recursive: true });
  manifest.locales[locale] = {};
  for (const module of Object.keys(data[locale]).sort()) {
    const byCode = data[locale][module];
    const messages = {};
    for (const code of Object.keys(byCode).sort()) messages[code] = byCode[code].message;
    const body = JSON.stringify(messages);
    const hash = crypto.createHash("sha1").update(body).digest("hex").slice(0, 8);
    const file = `${locale}/${safeName(module)}.json`;
    if (fs.existsSync(path.join(outDir, file))) throw new Error(`Two modules map to the same file name: ${file}`);
    fs.writeFileSync(path.join(outDir, file), body);
    manifest.locales[locale][module] = `${file}?v=${hash}`;
    report.push({ locale, module, keys: Object.keys(messages).length, bytes: Buffer.byteLength(body) });
  }
}
fs.writeFileSync(path.join(outDir, "manifest.json"), JSON.stringify(manifest, null, 2) + "\n");

report.sort((a, b) => b.bytes - a.bytes);
console.log(`Rows read: ${total}, skipped: ${skipped}`);
console.log(`Files written: ${report.length} in ${outDir}`);
console.log("Largest modules:");
report.slice(0, 10).forEach((r) => console.log(`  ${r.locale} ${r.module.padEnd(32)} ${String(r.keys).padStart(6)} keys ${Math.round(r.bytes / 1024)} KB`));
