// Values of the mail server that are half filled in must stop the render, with the name of the value.
const assert = require("node:assert/strict");
const { spawnSync } = require("node:child_process");
const { join } = require("node:path");
const { test } = require("node:test");

const base = ["mail.enabled=true", "stalwart.hostname=mx.a.test", "stalwart.domains={a.test}", "stalwart.oidc.issuer=https://issuer.test"];

function render(values) {
  const args = ["template", "oba", join(__dirname, "../oba"), "--show-only", "templates/stalwart.yaml"];
  return spawnSync("helm", [...args, ...[...base, ...values].flatMap((value) => ["--set", value])], { encoding: "utf8" });
}

const accepted = {
  "the smallest set": [],
};

const refused = [
  [["stalwart.oidc.audience="], "stalwart.oidc.audience is empty"],
  [["stalwart.oidc.usernameClaim="], "stalwart.oidc.usernameClaim is empty"],
  [["stalwart.relay.username=u"], "stalwart.relay"],
  [["stalwart.relay.host=r.test", "stalwart.relay.username=u"], "stalwart.relay.username needs stalwart.relay.existingSecret"],
  [["stalwart.relay.host=r.test", "stalwart.relay.existingSecret=s"], "stalwart.relay.existingSecret needs stalwart.relay.username"],
];

for (const [name, values] of Object.entries(accepted)) {
  test(`renders ${name}`, () => {
    const { status, stderr } = render(values);
    assert.equal(status, 0, stderr);
  });
}

for (const [values, message] of refused) {
  test(`refuses ${values.join(" ")}`, () => {
    const { status, stderr } = render(values);
    assert.notEqual(status, 0);
    assert.ok(stderr.includes(message), stderr);
  });
}
