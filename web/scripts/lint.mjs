import { readdir } from "node:fs/promises";
import { join } from "node:path";
import { spawnSync } from "node:child_process";

const roots = ["src", "tests", "scripts"];
const files = [];
async function walk(path) {
  for (const entry of await readdir(path, { withFileTypes: true })) {
    const full = join(path, entry.name);
    if (entry.isDirectory()) await walk(full);
    else if (entry.isFile() && full.endsWith(".js") || entry.isFile() && full.endsWith(".mjs")) files.push(full);
  }
}
for (const root of roots) { try { await walk(root); } catch (error) { if (error.code !== "ENOENT") throw error; } }
files.push("config.js", "sw.js");
const unique = [...new Set(files)].sort();
let failed = false;
for (const file of unique) {
  const result = spawnSync(process.execPath, ["--check", file], { encoding: "utf8" });
  if (result.status !== 0) {
    failed = true;
    process.stderr.write(`✗ ${file}\n${result.stderr}`);
  }
}
if (failed) process.exit(1);
console.log(`Lint passed: syntax checked ${unique.length} JavaScript files.`);
