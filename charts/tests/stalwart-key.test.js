// The key the API manages mailboxes with. A new one needs a restart of the API, so the setup replaces only a key that
// Stalwart really refuses, and never one it could not check.
const assert = require("node:assert/strict");
const { test } = require("node:test");
const { setup } = require("./fixtures/setup.js");

const plan = [
  'expire Account oba-accounts {"name":"oba-accounts"} oba-accounts',
  'upsert Account accounts {"name":"oba-accounts"} {"name":"oba-accounts"}',
  'key ApiKey accounts oba-accounts {"description":"Oba"}',
];
const secret = (key) => JSON.stringify({ data: { "api-key": Buffer.from(key).toString("base64") } }, null, 2);
const existing = { ids: { Account: ["a1"], ApiKey: ["k1"] } };
const expired = ({ calls }) => calls.some(({ args }) => args["#destroy"]);

test("makes the first key and writes it to the Secret", () => {
  const { status, output, secret: written } = setup(plan, { session: { status: 401 } }, secret(""));
  assert.equal(status, 0, output);
  assert.deepEqual(JSON.parse(written), { stringData: { "api-key": "new-key" } });
  assert.match(output, /Restart the API once/);
  assert.ok(!output.includes("new-key"));
});

test("keeps a key that works", () => {
  const result = setup(plan, { ...existing, session: { status: 200, username: "oba-accounts@a.test" } }, secret("old-key"));
  assert.equal(result.status, 0, result.output);
  assert.ok(!expired(result));
  assert.equal(result.secret, secret("old-key"));
});

for (const [name, session] of [["refused", { status: 401 }], ["of another account", { status: 200, username: "ann@a.test" }]]) {
  test(`replaces a key that is ${name}`, () => {
    const result = setup(plan, { ids: { Account: ["a1"] }, session }, secret("old-key"));
    assert.equal(result.status, 0, result.output);
    assert.ok(expired(result));
    assert.match(result.secret, /new-key/);
  });
}

for (const [name, session] of [["an error", { status: 500 }], ["too many requests", { status: 429 }], ["no answer", {}]]) {
  test(`stops and keeps the key when its check ends in ${name}`, () => {
    const result = setup(plan, { ...existing, session }, secret("old-key"));
    assert.equal(result.status, 1);
    assert.ok(!expired(result));
    assert.equal(result.secret, secret("old-key"));
    assert.match(result.output, /could not check the key/);
  });
}

test("removes the account when nobody uses it", () => {
  const result = setup(['expire Account - {"name":"oba-accounts"} oba-accounts']);
  assert.equal(result.status, 0, result.output);
  assert.ok(expired(result));
});
