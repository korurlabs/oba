// The setup writes the chart's settings into the mail server before it starts. It must stop, with the reason, on
// everything it could not write: the server would otherwise run with settings nobody chose.
const assert = require("node:assert/strict");
const { test } = require("node:test");
const { setup } = require("./fixtures/setup.js");

test("writes the settings and stops the server", () => {
  const { status, output, calls } = setup(['set Http - - {"a":1}', 'upsert Domain domain-0 {"name":"a.test"} {"name":"a.test"}']);
  assert.equal(status, 0, output);
  assert.match(output, /Stalwart is set up/);
  assert.deepEqual(calls.map(({ method }) => method), ["x:Http/set", "x:Domain/query", "x:Domain/set", "x:Domain/get"]);
  assert.deepEqual(calls[2].args, { create: { new: { name: "a.test" } } });
});

test("changes an object that exists", () => {
  const { calls } = setup(['upsert Domain domain-0 {"name":"a.test"} {"name":"a.test"}'], { ids: { Domain: ["d1"] } });
  assert.deepEqual(calls[1].args, { update: { d1: { name: "a.test" } } });
});

test("stops on a change that is refused inside a good answer", () => {
  const { status, output } = setup(["set Http - - {}"], { refuses: "Http" });
  assert.equal(status, 1);
  assert.match(output, /Stalwart refused Http: .*forbidden/);
});

test("stops when a new object has no id for the later steps", () => {
  const { status, output } = setup(['upsert Domain domain-0 {"name":"a.test"} {"name":"a.test"}'], { withoutId: true });
  assert.equal(status, 1);
  assert.match(output, /gave no id for Domain/);
});

test("stops when the server ends early", () => {
  const { status, output } = setup(["set Http - - {}"], { dies: true });
  assert.equal(status, 1);
  assert.match(output, /stopped before it could be set up/);
});

test("waits five minutes by the clock for an issuer that never answers", () => {
  const { status, output, seconds, calls } = setup(['upsert Directory sign-in {} {"issuerUrl":"https://issuer.test"}']);
  assert.equal(status, 1);
  assert.match(output, /Stopped: the issuer https:\/\/issuer\.test/);
  assert.ok(seconds >= 300 && seconds <= 315, `${seconds} seconds`);
  assert.deepEqual(calls, []);
});
