// The web apps list Mail only while the chart serves it, which they learn from MAIL_ENABLED.
const assert = require("node:assert/strict");
const { spawnSync } = require("node:child_process");
const { test } = require("node:test");
const { join } = require("node:path");

const webApps = ["kazan", "skills", "kalkan", "otak", "drive", "chat", "ulak", "account", "mail"];

// The environment of each Deployment, by component.
function envByComponent(values) {
  const args = ["template", "oba", join(__dirname, "../oba"), "--show-only", "templates/deployment.yaml"];
  const { status, stdout, stderr } = spawnSync("helm", [...args, ...values.flatMap((value) => ["--set", value])], {
    encoding: "utf8",
  });
  assert.equal(status, 0, stderr);
  const env = {};
  for (const document of stdout.split(/^---$/m)) {
    const component = document.match(/app\.kubernetes\.io\/component: (\S+)/)?.[1];
    if (!component) continue;
    env[component] = [...document.matchAll(/- name: (\S+)\n\s+value: "?([^"\n]*)"?/g)].map(([, name, value]) => [name, value]);
  }
  return env;
}

const mailEnabled = (entries) => entries.filter(([name]) => name === "MAIL_ENABLED");

test("without mail.enabled no web app is told that Mail is served", () => {
  const env = envByComponent([]);
  for (const [component, entries] of Object.entries(env)) assert.deepEqual(mailEnabled(entries), [], component);
});

test("with mail.enabled every web app, and not the API, gets MAIL_ENABLED=true", () => {
  const env = envByComponent(["mail.enabled=true"]);
  for (const component of webApps) assert.deepEqual(mailEnabled(env[component]), [["MAIL_ENABLED", "true"]], component);
  assert.deepEqual(mailEnabled(env.api), []);
});

test("a MAIL_ENABLED a web app sets itself is kept and not duplicated", () => {
  const env = envByComponent(["mail.enabled=true", "kazan.env[0].name=MAIL_ENABLED", "kazan.env[0].value=false"]);
  assert.deepEqual(mailEnabled(env.kazan), [["MAIL_ENABLED", "false"]]);
});
