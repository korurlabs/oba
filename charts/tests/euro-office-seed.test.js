// Runs the script that copies the editor's PostgreSQL cluster onto an empty volume, taken from the template. A copy
// that was cut off must never count as a finished one: PostgreSQL would run on half a cluster, on every later start.
const assert = require("node:assert/strict");
const { spawnSync } = require("node:child_process");
const { chmodSync, existsSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, rmSync, statSync, writeFileSync } = require("node:fs");
const { tmpdir } = require("node:os");
const { join } = require("node:path");
const { afterEach, beforeEach, test } = require("node:test");

const template = readFileSync(join(__dirname, "../oba/templates/euro-office.yaml"), "utf8");
const [, block] = template.match(/name: seed-postgresql[\s\S]*?- \|\n([\s\S]*?)\n {10}securityContext:/);
const seed = block.replace(/^ {14}/gm, "");

let root;
let image;
let volume;

beforeEach(() => {
  root = mkdtempSync(join(tmpdir(), "seed-"));
  image = join(root, "image");
  volume = join(root, "volume");
  mkdirSync(join(image, "16/main/base"), { recursive: true });
  writeFileSync(join(image, "16/main/PG_VERSION"), "16\n");
  writeFileSync(join(image, "16/main/base/1"), "table");
  chmodSync(join(image, "16/main"), 0o700);
  chmodSync(image, 0o755);
  mkdirSync(volume);
  chmodSync(volume, 0o750);
});

afterEach(() => rmSync(root, { recursive: true }));

function run(path = process.env.PATH) {
  assert.ok(seed.includes("/var/lib/postgresql") && seed.includes("/seed/"));
  const script = seed.replaceAll("/var/lib/postgresql", image).replaceAll(/(?<=[ =])\/seed/g, volume);
  return spawnSync("sh", ["-c", script], { encoding: "utf8", env: { PATH: path } });
}

function assertSeeded() {
  assert.deepEqual(readdirSync(volume), ["16"]);
  assert.equal(readFileSync(join(volume, "16/main/base/1"), "utf8"), "table");
  assert.equal(statSync(join(volume, "16/main")).mode & 0o777, 0o700);
  assert.equal(statSync(volume).mode & 0o777, 0o755);
}

test("copies the cluster once", () => {
  assert.equal(run().status, 0);
  assertSeeded();
  writeFileSync(join(volume, "16/main/base/1"), "changed");
  assert.match(run().stdout, /nothing to seed/);
  assert.equal(readFileSync(join(volume, "16/main/base/1"), "utf8"), "changed");
});

test("starts again after a copy that was cut off", () => {
  const stubs = join(root, "stubs");
  mkdirSync(stubs);
  // Copies PG_VERSION only, then ends the script the way a killed container does.
  writeFileSync(join(stubs, "cp"), '#!/bin/sh\nmkdir -p "$3/main" && cat "$2/main/PG_VERSION" > "$3/main/PG_VERSION"\nkill -9 "$PPID"\n', { mode: 0o755 });
  assert.equal(run(`${stubs}:${process.env.PATH}`).signal, "SIGKILL");
  assert.ok(!existsSync(join(volume, "16")));
  assert.equal(run().status, 0);
  assertSeeded();
});

test("fails when the copy fails", () => {
  rmSync(join(image, "16"), { recursive: true });
  assert.notEqual(run().status, 0);
  assert.ok(!existsSync(join(volume, "16")));
});
