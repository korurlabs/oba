// Runs oba/files/stalwart-setup.sh with a plan, a stand-in for Stalwart and a clock of its own.
const assert = require("node:assert/strict");
const { spawnSync } = require("node:child_process");
const { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } = require("node:fs");
const { tmpdir } = require("node:os");
const { join } = require("node:path");

const original = readFileSync(join(__dirname, "../../oba/files/stalwart-setup.sh"), "utf8");
const realCurl = spawnSync("sh", ["-c", "command -v curl"], { encoding: "utf8" }).stdout.trim();
// Not the port of the script, which something else on this computer may use.
const port = 20000 + (process.pid % 20000);

const stubs = {
  stalwart: `exec "${process.execPath}" "${join(__dirname, "stalwart.js")}"`,
  date: 'cat "$TEST_CLOCK"',
  sleep: 'echo $(($(cat "$TEST_CLOCK") + $1)) > "$TEST_CLOCK"; [ "$1" -gt 1 ] || exec /bin/sleep 0.05',
  // The issuer takes ten seconds and gives no answer.
  curl: `case "$*" in
  *issuer.test*) echo $(($(cat "$TEST_CLOCK") + 10)) > "$TEST_CLOCK"; exit 28 ;;
  *) exec "${realCurl}" "$@" ;;
esac`,
};

function setup(plan, state = {}) {
  const root = mkdtempSync(join(tmpdir(), "stalwart-setup-"));
  try {
    const bin = join(root, "bin");
    mkdirSync(bin);
    for (const [name, body] of Object.entries(stubs)) writeFileSync(join(bin, name), `#!/bin/sh\n${body}\n`, { mode: 0o755 });
    assert.equal(original.split("port=8081").length, 2);
    writeFileSync(join(root, "setup.sh"), original.replace("port=8081", `port=${port}`));
    const files = { plan: `${plan.join("\n")}\n`, state: JSON.stringify(state), clock: "1000", calls: "" };
    for (const [name, content] of Object.entries(files)) writeFileSync(join(root, name), content);
    const { status, stdout, stderr } = spawnSync("sh", [join(root, "setup.sh")], {
      encoding: "utf8",
      timeout: 30000,
      env: {
        PATH: `${bin}:${process.env.PATH}`,
        CONFIG_PATH: join(root, "config.json"),
        TEST_STATE: join(root, "state"),
        TEST_CLOCK: join(root, "clock"),
        TEST_CALLS: join(root, "calls"),
      },
    });
    const calls = readFileSync(join(root, "calls"), "utf8").trim().split("\n").filter(Boolean).map((line) => JSON.parse(line));
    return {
      status,
      output: stdout + stderr,
      calls: calls.map(([method, args]) => ({ method, args })),
      seconds: Number(readFileSync(join(root, "clock"), "utf8")) - 1000,
    };
  } finally {
    rmSync(root, { recursive: true });
  }
}

module.exports = { setup };
