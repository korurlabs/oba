// Renders the chart with the mail server on, and reads the steps the setup would write into Stalwart.
const assert = require("node:assert/strict");
const { spawnSync } = require("node:child_process");
const { join } = require("node:path");

const base = ["mail.enabled=true", "stalwart.hostname=mx.a.test", "stalwart.domains={a.test}", "stalwart.oidc.issuer=https://issuer.test"];

function render(values, template = "stalwart.yaml") {
  const args = ["template", "oba", join(__dirname, "../../oba"), "--show-only", `templates/${template}`];
  return spawnSync("helm", [...args, ...[...base, ...values].flatMap((value) => ["--set", value])], { encoding: "utf8" });
}

function manifest(values, template) {
  const { status, stdout, stderr } = render(values, template);
  assert.equal(status, 0, stderr);
  return stdout;
}

// The steps by object. A guard or an expire names the same object as the step after it, so it gets a
// name of its own.
function plan(values) {
  const [, block] = manifest(values).match(/\n {2}plan: \|\n((?: {4}.*\n)+)/);
  const steps = {};
  for (const line of block.trimEnd().split("\n")) {
    const [, verb, object, reference, filter, value] = line.trim().match(/^(\S+) (\S+) (\S+) (\S+) (.+)$/);
    const name = ["guard", "expire"].includes(verb) ? `${verb} ${object}` : object;
    assert.ok(!(name in steps), `two steps for ${name}`);
    steps[name] = { verb, reference, filter, value: value.startsWith("{") ? JSON.parse(value) : value };
  }
  return steps;
}

module.exports = { manifest, plan, render };
