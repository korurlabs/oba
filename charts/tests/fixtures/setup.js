// Runs oba/files/stalwart-setup.sh with a plan, a stand-in for Stalwart and a clock of its own.
const assert = require("node:assert/strict");
const { spawnSync } = require("node:child_process");
const { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } = require("node:fs");
const { tmpdir } = require("node:os");
const { join } = require("node:path");

const original = readFileSync(join(__dirname, "../../oba/files/stalwart-setup.sh"), "utf8");
const realCurl = spawnSync("sh", ["-c", "command -v curl"], { encoding: "utf8" }).stdout.trim();
// Not the port of the script, which something else on this computer may use.
const port = 20000 + (process.pid % 20000);
const account = "account=/var/run/secrets/kubernetes.io/serviceaccount";

const stubs = {
  stalwart: `exec "${process.execPath}" "${join(__dirname, "stalwart.js")}"`,
  date: 'cat "$TEST_CLOCK"',
  sleep: 'echo $(($(cat "$TEST_CLOCK") + $1)) > "$TEST_CLOCK"; [ "$1" -gt 1 ] || exec /bin/sleep 0.05',
  // The issuer takes ten seconds and gives no answer. The Kubernetes API keeps one Secret in a file.
  curl: `case "$*" in
  *issuer.test*) echo $(($(cat "$TEST_CLOCK") + 10)) > "$TEST_CLOCK"; exit 28 ;;
  *-X\\ PATCH*/api/v1/*) cat > "$TEST_SECRET" ;;
  */api/v1/*) cat "$TEST_SECRET" ;;
  *) exec "${realCurl}" "$@" ;;
esac`,
};

function setup(plan, state = {}, secret = "") {
  const root = mkdtempSync(join(tmpdir(), "stalwart-setup-"));
  try {
    const bin = join(root, "bin");
    mkdirSync(bin);
    for (const [name, body] of Object.entries(stubs)) writeFileSync(join(bin, name), `#!/bin/sh\n${body}\n`, { mode: 0o755 });
    assert.equal(original.split("port=8081").length, 2);
    assert.equal(original.split(account).length, 2);
    writeFileSync(join(root, "setup.sh"), original.replace("port=8081", `port=${port}`).replace(account, `account="${root}"`));
    const files = { plan: `${plan.join("\n")}\n`, state: JSON.stringify(state), secret, clock: "1000", calls: "", namespace: "oba", token: "token", "ca.crt": "" };
    for (const [name, content] of Object.entries(files)) writeFileSync(join(root, name), content);
    const { status, stdout, stderr } = spawnSync("sh", [join(root, "setup.sh")], {
      encoding: "utf8",
      timeout: 30000,
      env: {
        PATH: `${bin}:${process.env.PATH}`,
        CONFIG_PATH: join(root, "config.json"),
        KUBERNETES_SERVICE_HOST: "kubernetes.test",
        KUBERNETES_SERVICE_PORT: "443",
        TEST_STATE: join(root, "state"),
        TEST_SECRET: join(root, "secret"),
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
      secret: existsSync(join(root, "secret")) ? readFileSync(join(root, "secret"), "utf8") : "",
    };
  } finally {
    rmSync(root, { recursive: true });
  }
}

module.exports = { setup };
