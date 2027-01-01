#!/usr/bin/env node
import { execFileSync } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

const SCRIPT_DIR = path.dirname(fileURLToPath(import.meta.url));
const REPO_ROOT = path.resolve(SCRIPT_DIR, "..");
const SEED_DEST = path.join(
  REPO_ROOT,
  "app",
  "src",
  "main",
  "assets",
  "tutorial",
  "tutorial-seed-v1.cupcakebackup"
);
const LEGACY_TUTORIALS_DIR = path.join(
  REPO_ROOT,
  "app",
  "src",
  "main",
  "assets",
  "tutorial",
  "tutorials"
);
const FLAVOR_TARGETS = [
  {
    target: "android-play",
    dest: path.join(REPO_ROOT, "app", "src", "play", "assets", "tutorial", "tutorials")
  },
  {
    target: "android-foss",
    dest: path.join(REPO_ROOT, "app", "src", "foss", "assets", "tutorial", "tutorials")
  }
];
const CONTRACT_DEST = path.join(REPO_ROOT, "app", "src", "test", "resources");
const FIXTURES_DEST = path.join(REPO_ROOT, "app", "src", "test", "resources", "tutorial-v2-fixtures");
const CONTRACT_FILES = [
  "tutorial-contract-screens.json",
  "tutorial-contract-anchors.json",
  "tutorial-contract-fields.json",
  "tutorial-contract-targets.json",
  "tutorial-contract-capabilities.json"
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
  const fixturesSrc = path.join(sourceDir, "fixtures", "v2");
  if (!fs.existsSync(path.join(fixturesSrc, "manifest.json"))) {
    throw new Error(`cupcake-tutorials v2 fixtures not found at ${fixturesSrc}`);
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
    if (fs.existsSync(SEED_DEST)) {
      args.push("--existing-seed", SEED_DEST);
    }

    execFileSync(process.execPath, args, { env, stdio: "inherit" });

    const builtSeed = path.join(tempDir, "android-play", "tutorial-seed-v1.cupcakebackup");
    const builtContract = path.join(tempDir, "contract");

    if (checkOnly) {
      const diffs = [];
      if (fs.existsSync(LEGACY_TUTORIALS_DIR)) {
        diffs.push("bundle: unexpected legacy main/assets/tutorial/tutorials directory");
      }
      if (!fs.existsSync(SEED_DEST)) {
        diffs.push("seed: missing tutorial-seed-v1.cupcakebackup");
      } else if (!fs.readFileSync(builtSeed).equals(fs.readFileSync(SEED_DEST))) {
        diffs.push("seed: modified tutorial-seed-v1.cupcakebackup");
      }
      for (const { target, dest } of FLAVOR_TARGETS) {
        diffs.push(
          ...compareDirectoryExact(
            path.join(tempDir, target, "tutorials"),
            dest,
            `target:${target}`
          )
        );
      }
      diffs.push(
        ...compareSelectedFiles(builtContract, CONTRACT_DEST, CONTRACT_FILES, "contract"),
        ...compareDirectoryExact(fixturesSrc, FIXTURES_DEST, "fixtures:v2")
      );
      if (diffs.length > 0) {
        console.error("Android tutorial bundles are out of sync:");
        for (const line of diffs) {
          console.error(`  - ${line}`);
        }
        process.exit(1);
      }
      console.log("Android tutorial bundles (android-play, android-foss), contracts, and v2 fixtures are in sync.");
      return;
    }

    fs.mkdirSync(path.dirname(SEED_DEST), { recursive: true });
    fs.copyFileSync(builtSeed, SEED_DEST);
    fs.rmSync(LEGACY_TUTORIALS_DIR, { recursive: true, force: true });
    for (const { target, dest } of FLAVOR_TARGETS) {
      copyDirectoryExact(path.join(tempDir, target, "tutorials"), dest);
    }
    fs.mkdirSync(CONTRACT_DEST, { recursive: true });
    for (const name of CONTRACT_FILES) {
      fs.copyFileSync(path.join(builtContract, name), path.join(CONTRACT_DEST, name));
    }
    copyDirectoryExact(fixturesSrc, FIXTURES_DEST);
    console.log("Synced Android tutorial bundles (android-play, android-foss), contracts, and v2 fixtures.");
  } finally {
    fs.rmSync(tempDir, { recursive: true, force: true });
  }
}

main();
