// What the values make of the mail server, read from the steps that the setup writes into it.
const assert = require("node:assert/strict");
const { test } = require("node:test");
const { manifest, plan } = require("./fixtures/plan.js");

const local = { 0: { if: "is_local_domain(rcpt_domain)", then: "'local'" } };
const relay = ["stalwart.outgoing=relay", "stalwart.relay.host=r.test"];

function assertNoScript({ SieveSystemScript, MtaStageData }) {
  assert.deepEqual(SieveSystemScript.value, {});
  assert.deepEqual(MtaStageData.value.script, { match: {}, else: "false" });
}

test("direct sends mail for other domains to their own mail server", () => {
  const steps = plan([]);
  const { route, tls } = steps.MtaOutboundStrategy.value;
  assert.deepEqual(route, { match: local, else: "'mx'" });
  assert.equal(tls.else, "'default'");
  assert.deepEqual(steps.MtaRoute.value, { local: { "@type": "Local", name: "local" }, mx: { "@type": "Mx", name: "mx" } });
  assertNoScript(steps);
});

test("relay hands all mail for other domains to the relay, over TLS with a valid certificate only", () => {
  const steps = plan([...relay, "stalwart.relay.port=2525", "stalwart.relay.username=u", "stalwart.relay.existingSecret=s"]);
  const { route, tls } = steps.MtaOutboundStrategy.value;
  assert.deepEqual(route, { match: local, else: "'relay'" });
  // No rule may lead to invalid-tls: the password would go to whoever answers.
  assert.deepEqual(tls, { match: {}, else: "'relay'" });
  const strategy = steps.MtaTlsStrategy.value.relay;
  assert.equal(strategy.name, "relay");
  assert.equal(strategy.startTls, "require");
  assert.ok(!strategy.allowInvalidCerts);
  const { host, port, auth } = steps.MtaRoute.value.relay;
  assert.deepEqual([host, port, auth.username, auth.secret.variableName], ["r.test", 2525, "u", "RELAY_PASSWORD"]);
  assertNoScript(steps);
});

test("relay without a user sends no password", () => {
  const values = [...relay];
  assert.ok(!JSON.stringify(plan(values).MtaRoute.value.relay).includes("RELAY_PASSWORD"));
  assert.ok(!manifest(values).includes("name: RELAY_PASSWORD"));
});

test("none keeps mail inside and tells a signed-in sender", () => {
  const steps = plan(["stalwart.outgoing=none"]);
  assert.deepEqual(steps.MtaOutboundStrategy.value.route, { match: local, else: "'local'" });
  const script = steps.SieveSystemScript.value["local-only"];
  assert.equal(script.name, "local-only");
  assert.equal(script.isActive, true);
  assert.match(script.contents, /!is_local_domain\(domain\)[^}]*reject "550 /);
  assert.deepEqual(steps.MtaStageData.value.script, { match: { 0: { if: "!is_empty(authenticated_as)", then: "'local-only'" } }, else: "false" });
});

const volume = /persistentVolumeClaim:/;
const config = (text) => JSON.parse(JSON.parse(text.match(/ {2}config\.json: (".*")\n/)[1]));

test("without a database and a blob store, everything is on the volume", () => {
  const steps = plan([]);
  assert.equal(steps["guard Domain"].reference, "volume");
  assert.deepEqual(steps.BlobStore.value, { "@type": "Default" });
  const text = manifest([]);
  assert.equal(config(text)["@type"], "RocksDb");
  assert.match(text, volume);
});

test("a PostgreSQL database takes the place of the volume", () => {
  const values = ["host=db.test", "port=6432", "database=mail", "username=u", "existingSecret=s"].map((value) => `stalwart.postgresql.${value}`);
  const text = manifest(values);
  const { host, port, database, authUsername, useTls, authSecret } = config(text);
  assert.deepEqual([host, port, database, authUsername, useTls], ["db.test", 6432, "mail", "u", true]);
  assert.equal(authSecret.variableName, "POSTGRESQL_PASSWORD");
  assert.match(text, /name: POSTGRESQL_PASSWORD\n\s+valueFrom:\n\s+secretKeyRef:\n\s+name: s\n/);
  assert.doesNotMatch(text, volume);
  assert.equal(plan(values)["guard Domain"].reference, "db.test/mail");
});

test("Azure Blob Storage takes the messages", () => {
  const steps = plan(["type=azure", "azure.storageAccount=account", "azure.container=mail"].map((value) => `stalwart.blobStore.${value}`));
  const place = { "@type": "Azure", storageAccount: "account", container: "mail" };
  assert.deepEqual(steps.BlobStore.value, { ...place, auth: { "@type": "WorkloadIdentity" } });
  assert.deepEqual(steps["guard BlobStore"].value, place);
  assert.equal(steps["guard BlobStore"].reference, "account/mail");
});

test("S3 takes the messages", () => {
  const values = ["type=s3", "existingSecret=s", "s3.url=https://s3.test", "s3.bucket=mail"].map((value) => `stalwart.blobStore.${value}`);
  const steps = plan(values);
  const { bucket, region, accessKeyId, secretKey } = steps.BlobStore.value;
  assert.deepEqual([bucket, region.url], ["mail", "https://s3.test"]);
  assert.deepEqual([accessKeyId.variableName, secretKey.variableName], ["S3_ACCESS_KEY_ID", "S3_SECRET_KEY"]);
  assert.deepEqual(steps["guard BlobStore"].value, { "@type": "S3", bucket: "mail", url: "https://s3.test" });
  assert.match(manifest(values), /name: S3_SECRET_KEY\n\s+valueFrom:\n\s+secretKeyRef:\n\s+name: s\n/);
});
