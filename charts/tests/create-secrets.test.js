// Runs oba/files/create-secrets.js the way its Job does, against a local HTTPS server in the place of the Kubernetes
// API. The Job is the only thing that makes the Secrets, so it may end with 0 only when every Secret is there.
const assert = require("node:assert/strict");
const { execFileSync, spawn } = require("node:child_process");
const { mkdtempSync, readFileSync, rmSync, writeFileSync } = require("node:fs");
const { createServer } = require("node:https");
const { tmpdir } = require("node:os");
const { join } = require("node:path");
const { after, before, test } = require("node:test");

const account = mkdtempSync(join(tmpdir(), "create-secrets-"));
const original = readFileSync(join(__dirname, "../oba/files/create-secrets.js"), "utf8");
let script;
let server;
let answer;
let requests;

// Replaces a constant of the script, and fails when the script no longer has it.
function replace(text, from, to) {
  assert.equal(text.split(from).length, 2, `The script has "${from}" once`);
  return text.replace(from, to);
}

before(async () => {
  // Made here, so that no private key is in the repository.
  execFileSync("openssl", [
    "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "2", "-subj", "/CN=kubernetes",
    "-addext", "subjectAltName=IP:127.0.0.1",
    "-keyout", join(account, "ca.key"), "-out", join(account, "ca.crt"),
  ], { stdio: "ignore" });
  writeFileSync(join(account, "token"), "a-token\n");
  writeFileSync(join(account, "namespace"), "oba");
  script = replace(original, "/var/run/secrets/kubernetes.io/serviceaccount", account);
  server = createServer(
    { key: readFileSync(join(account, "ca.key")), cert: readFileSync(join(account, "ca.crt")) },
    (request, response) => {
      let body = "";
      request.on("data", (part) => (body += part));
      request.on("end", () => {
        requests.push({ request, secret: JSON.parse(body) });
        answer(response, requests.length);
      });
    },
  );
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
});

after(() => {
  server.closeAllConnections();
  server.close();
  rmSync(account, { recursive: true });
});

function run(respond, secrets = { "oba-keys": ["FIRST", "SECOND"] }) {
  answer = respond;
  requests = [];
  return new Promise((resolve) => {
    const child = spawn(process.execPath, ["-e", script], {
      env: {
        KUBERNETES_SERVICE_HOST: "127.0.0.1",
        KUBERNETES_SERVICE_PORT: String(server.address().port),
        SECRETS: JSON.stringify(secrets),
      },
      // Longer than the script waits itself, so that a slow computer never decides the result.
      timeout: 30000,
    });
    let output = "";
    child.stdout.on("data", (part) => (output += part));
    child.stderr.on("data", (part) => (output += part));
    child.on("close", (code) => resolve({ code, output }));
  });
}

const status = (code) => (response) => response.writeHead(code).end("{}");

// The headers arrive, then the connection closes before the announced body does.
const cut = (code) => (response) => {
  response.writeHead(code, { "Content-Length": 1000 });
  response.write("{");
  setTimeout(() => response.destroy(), 50);
};

test("creates every Secret, each key with its own value, and prints none", async () => {
  const { code, output } = await run(status(201), { "oba-one": ["FIRST", "SECOND"], "oba-two": ["THIRD"], "oba-empty": [] });
  assert.equal(code, 0, output);
  assert.deepEqual(requests.map(({ secret }) => secret.metadata.name), ["oba-one", "oba-two", "oba-empty"]);
  assert.deepEqual(requests.map(({ secret }) => Object.keys(secret.stringData)), [["FIRST", "SECOND"], ["THIRD"], []]);
  const values = requests.flatMap(({ secret }) => Object.values(secret.stringData));
  assert.equal(new Set(values).size, 3);
  for (const value of values) {
    assert.match(value, /^[0-9a-f]{64}$/);
    assert.ok(!output.includes(value));
  }
  const [{ request }] = requests;
  assert.equal(`${request.method} ${request.url}`, "POST /api/v1/namespaces/oba/secrets");
  assert.equal(request.headers.authorization, "Bearer a-token");
});

test("keeps a Secret that exists", async () => {
  const { code, output } = await run(status(409));
  assert.equal(code, 0, output);
  assert.match(output, /oba-keys exists and is kept/);
});

for (const refusal of [200, 403, 500]) {
  test(`fails on an answer ${refusal}`, async () => {
    const { code, output } = await run(status(refusal));
    assert.equal(code, 1);
    assert.match(output, new RegExp(`oba-keys was answered ${refusal}`));
  });
}

test("fails when a refusal is cut off", async () => {
  const { code, output } = await run(cut(500));
  assert.equal(code, 1);
  assert.match(output, /oba-keys was answered 500/);
});

test("counts a Secret as created when only the rest of the answer is lost", async () => {
  const { code, output } = await run(cut(201));
  assert.equal(code, 0, output);
  assert.match(output, /Created Secret oba-keys/);
});

test("fails when the connection closes without an answer", async () => {
  const { code, output } = await run((response) => response.destroy());
  assert.equal(code, 1);
  assert.notEqual(output, "");
});

test("fails when no answer comes in time", async () => {
  const whole = script;
  // Only here: on a busy computer the first answer can take longer than this.
  script = replace(script, "timeout: 15000", "timeout: 300");
  try {
    const { code, output } = await run(() => {});
    assert.equal(code, 1);
    assert.match(output, /did not answer in 15 seconds/);
  } finally {
    script = whole;
  }
});

test("fails when a later Secret is refused", async () => {
  const { code, output } = await run((response, count) => status(count === 1 ? 201 : 500)(response), { "oba-one": ["A"], "oba-two": ["B"] });
  assert.equal(code, 1);
  assert.match(output, /Created Secret oba-one[\s\S]*oba-two was answered 500/);
});

test("fails when the script ends with a Secret that is not settled", async () => {
  const whole = script;
  script = replace(script, "else reject(new Error(`Creating Secret ${name} was answered ${response.statusCode}.`));", "");
  try {
    assert.equal((await run(status(500))).code, 1);
  } finally {
    script = whole;
  }
});
