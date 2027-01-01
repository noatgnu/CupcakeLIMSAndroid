#!/usr/bin/env node
import { execFileSync } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

const SCRIPT_DIR = path.dirname(fileURLToPath(import.meta.url));
const REPO_ROOT = path.resolve(SCRIPT_DIR, "..");
const BUNDLE_DEST = path.join(REPO_ROOT, "app", "src", "main", "assets", "tutorial");
const CONTRACT_DEST = path.join(REPO_ROOT, "app", "src", "test", "resources");
const CONTRACT_FILES = [
  "tutorial-contract-screens.json",
  "tutorial-contract-anchors.json",
  "tutorial-contract-fields.json"
];

function parseArgs(argv) {
  let sourceDir = process.env.CUPCAKE_TUTORIALS_REPO
    ? path.resolve(process.env.CUPCAKE_TUTORIALS_REPO)
    : path.join(REPO_ROOT, "cupcake-tutorials");
  let checkOnly = false;
  for (let i = 0; i < argv.length; i += 1) {
    if (argv[i] === "--source" && argv[i + 1]) {
      sourceDir = path.resolve(argv[++i]);
    } else if (argv[i] === "--check") {
      checkOnly = true;
    } else {
      throw new Error(`Unknown argument: ${argv[i]}`);
    }
  }
  return { sourceDir, checkOnly };
}

function listFilesRecursive(rootDir, prefix = "") {
  const results = [];
  if (!fs.existsSync(rootDir)) {
    return results;
  }
  const entries = fs.readdirSync(rootDir, { withFileTypes: true }).sort((a, b) =>
    a.name.localeCompare(b.name)
  );
  for (const entry of entries) {
    if (entry.name === ".DS_Store") {
      continue;
    }
    const rel = prefix ? path.join(prefix, entry.name) : entry.name;
    const full = path.join(rootDir, entry.name);
    if (entry.isDirectory()) {
      results.push(...listFilesRecursive(full, rel));
    } else if (entry.isFile()) {
      results.push(rel);
    }
  }
  return results;
}

function copyDirectoryExact(srcDir, destDir) {
  const srcFiles = listFilesRecursive(srcDir);
  const srcSet = new Set(srcFiles);
  for (const rel of listFilesRecursive(destDir)) {
    if (!srcSet.has(rel)) {
      fs.rmSync(path.join(destDir, rel));
    }
  }
  for (const rel of srcFiles) {
    const srcPath = path.join(srcDir, rel);
    const destPath = path.join(destDir, rel);
    fs.mkdirSync(path.dirname(destPath), { recursive: true });
    fs.copyFileSync(srcPath, destPath);
  }
}

function compareDirectoryExact(expectedDir, actualDir, label) {
  const expectedFiles = listFilesRecursive(expectedDir);
  const actualFiles = listFilesRecursive(actualDir);
  const diffs = [];
  const expectedSet = new Set(expectedFiles);
  const actualSet = new Set(actualFiles);
  for (const rel of expectedFiles) {
    if (!actualSet.has(rel)) {
      diffs.push(`${label}: missing ${rel}`);
      continue;
    }
    const a = fs.readFileSync(path.join(expectedDir, rel));
    const b = fs.readFileSync(path.join(actualDir, rel));
    if (!a.equals(b)) {
      diffs.push(`${label}: modified ${rel}`);
    }
  }
  for (const rel of actualFiles) {
    if (!expectedSet.has(rel)) {
      diffs.push(`${label}: unexpected ${rel}`);
    }
  }
  return diffs;
}

function compareSelectedFiles(expectedDir, actualDir, filenames, label) {
  const diffs = [];
  for (const name of filenames) {
    const expectedPath = path.join(expectedDir, name);
    const actualPath = path.join(actualDir, name);
    if (!fs.existsSync(actualPath)) {
      diffs.push(`${label}: missing ${name}`);
      continue;
    }
    const a = fs.readFileSync(expectedPath);
    const b = fs.readFileSync(actualPath);
    if (!a.equals(b)) {
      diffs.push(`${label}: modified ${name}`);
    }
  }
  return diffs;
}

function main() {
  const { sourceDir, checkOnly } = parseArgs(process.argv.slice(2));
  const buildScript = path.join(sourceDir, "tools", "build.mjs");
  if (!fs.existsSync(buildScript)) {
    throw new Error(`cupcake-tutorials build script not found at ${buildScript}`);
  }

  const tempDir = fs.mkdtempSync(path.join(os.tmpdir(), "cupcake-tutorials-sync-"));
  try {
    const env = { ...process.env };
    if (
      !env.CUPCAKE_PORTABLE_FORMAT &&
      !fs.existsSync(path.join(sourceDir, "cupcake-portable-format", "tools", "lib")) &&
      fs.existsSync(path.join(REPO_ROOT, "cupcake-portable-format", "tools", "lib"))
    ) {
      env.CUPCAKE_PORTABLE_FORMAT = path.join(REPO_ROOT, "cupcake-portable-format");
    }

    const args = [buildScript, "--out", tempDir];
    const existingSeed = path.join(BUNDLE_DEST, "tutorial-seed-v1.cupcakebackup");
    if (fs.existsSync(existingSeed)) {
      args.push("--existing-seed", existingSeed);
    }

    execFileSync(process.execPath, args, { env, stdio: "inherit" });

    const builtBundle = path.join(tempDir, "bundle");
    const builtContract = path.join(tempDir, "contract");

    if (checkOnly) {
      const diffs = [
        ...compareDirectoryExact(builtBundle, BUNDLE_DEST, "bundle"),
        ...compareSelectedFiles(builtContract, CONTRACT_DEST, CONTRACT_FILES, "contract")
      ];
      if (diffs.length > 0) {
        console.error("Tutorial bundle is out of sync:");
        for (const line of diffs) {
          console.error(`  - ${line}`);
        }
        process.exit(1);
      }
      console.log("Android tutorial bundle and test contract are in sync.");
      return;
    }

    copyDirectoryExact(builtBundle, BUNDLE_DEST);
    fs.mkdirSync(CONTRACT_DEST, { recursive: true });
    for (const name of CONTRACT_FILES) {
      fs.copyFileSync(path.join(builtContract, name), path.join(CONTRACT_DEST, name));
    }
    console.log("Synced Android tutorial bundle and test contract.");
  } finally {
    fs.rmSync(tempDir, { recursive: true, force: true });
  }
}

main();
