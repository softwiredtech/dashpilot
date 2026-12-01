"use strict";
const fs = require("node:fs");
const path = require("node:path");

const SCHEMA_PATH = path.join(__dirname, "..", "dash-apps", "manifest.schema.json");
const APPS_DIR = path.join(__dirname, "..", "dash-apps");

const ROOT_KEYS = new Set(["$schema", "manifestVersion", "id", "settings", "requires", "canMessages"]);

const schema = JSON.parse(fs.readFileSync(SCHEMA_PATH, "utf8"));
const validSettings = new Set(schema.properties.settings.items.enum);
const validRequires = new Set(schema.properties.requires.items.enum);
const idRe = new RegExp(schema.properties.id.pattern);
const canMessageRe = new RegExp(schema.properties.canMessages.items.oneOf[0].pattern);

// Rive dashboards only need a manifest when they declare something.
const dirs = fs.readdirSync(APPS_DIR).filter(
  (name) =>
    name.startsWith("web-") ||
    (name.startsWith("rive-") && fs.existsSync(path.join(APPS_DIR, name, "manifest.json")))
);
if (dirs.length === 0) {
  console.error("No dash-apps found in dash-apps/web-*/");
  process.exit(1);
}

const errors = [];
for (const folder of dirs) {
  const manifestPath = path.join(APPS_DIR, folder, "manifest.json");
  if (!fs.existsSync(manifestPath)) {
    errors.push(`${folder}: missing manifest.json`);
    continue;
  }

  const m = JSON.parse(fs.readFileSync(manifestPath, "utf8"));

  for (const key of Object.keys(m)) {
    if (!ROOT_KEYS.has(key)) errors.push(`${folder}: unknown property "${key}"`);
  }
  const expectedVersion = schema.properties.manifestVersion.const;
  if (!Number.isInteger(m.manifestVersion) || m.manifestVersion !== expectedVersion) {
    errors.push(`${folder}: manifestVersion must be ${expectedVersion}`);
  }
  if (typeof m.id !== "string" || !idRe.test(m.id)) {
    errors.push(`${folder}: id must match ${schema.properties.id.pattern}`);
  }
  if (!Array.isArray(m.settings)) {
    errors.push(`${folder}: settings must be an array`);
  } else {
    const seen = new Set();
    for (const s of m.settings) {
      if (!validSettings.has(s)) errors.push(`${folder}/settings: "${s}" is not a valid setting`);
      if (seen.has(s)) errors.push(`${folder}/settings: "${s}" is duplicated`);
      seen.add(s);
    }
  }

  if (m.requires !== undefined) {
    if (!Array.isArray(m.requires)) {
      errors.push(`${folder}: requires must be an array`);
    } else {
      const seen = new Set();
      for (const r of m.requires) {
        if (!validRequires.has(r)) errors.push(`${folder}/requires: "${r}" is not a valid requirement`);
        if (seen.has(r)) errors.push(`${folder}/requires: "${r}" is duplicated`);
        seen.add(r);
      }
    }
  }

  if (m.canMessages !== undefined) {
    if (!Array.isArray(m.canMessages)) {
      errors.push(`${folder}: canMessages must be an array`);
    } else {
      for (const c of m.canMessages) {
        const name = typeof c === "string" ? c : c && c.message;
        const bus = typeof c === "string" ? undefined : c && c.bus;
        if (typeof name !== "string" || !canMessageRe.test(name)) {
          errors.push(`${folder}/canMessages: ${JSON.stringify(c)} is not a DBC message name`);
        } else if (bus !== undefined && !(Number.isInteger(bus) && bus >= 0 && bus <= 3)) {
          errors.push(`${folder}/canMessages: "${name}" bus must be 0-3`);
        }
      }
    }
  }

  if (m.id !== undefined && typeof m.id === "string") {
    const expectedFolder = `${folder.split("-")[0]}-${m.id}`;
    if (folder !== expectedFolder) {
      errors.push(`${folder}: folder name does not match id "${m.id}" (expected "${expectedFolder}")`);
    }
  }
}

if (errors.length > 0) {
  console.error(`Manifest validation failed:\n${errors.map((e) => `  - ${e}`).join("\n")}`);
  process.exit(1);
}

console.log(`${dirs.length} dash-app manifests valid`);
