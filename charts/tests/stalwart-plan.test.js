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

test("the setup and the server read the database password from the key that is named", () => {
  const values = ["host=db.test", "existingSecret=s"].map((value) => `stalwart.postgresql.${value}`);
  const keys = (text) => [...text.matchAll(/name: POSTGRESQL_PASSWORD\n\s+valueFrom:\n\s+secretKeyRef:\n\s+name: s\n\s+key: (\S+)\n/g)].map(([, key]) => key);
  assert.deepEqual(keys(manifest(values)), ["password", "password"]);
  const named = manifest([...values, "stalwart.postgresql.existingSecretPasswordKey=DB_PASSWORD"]);
  assert.deepEqual(keys(named), ["DB_PASSWORD", "DB_PASSWORD"]);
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

const accounts = ["stalwart.accounts.domains={org-1:sign-in.test:a.test}"];
const documents = (text) => text.split(/^---$/m);
const deployment = (name, values) => documents(manifest(values, "deployment.yaml")).find((text) => text.includes(`\n  name: ${name}\n`));

test("mailboxes from Oba need an account that holds one right more than its key", () => {
  const steps = plan(accounts);
  assert.deepEqual([steps["expire Account"].reference, steps["expire Account"].value], ["oba-stalwart-accounts", "oba-accounts"]);
  const { enabledPermissions, disabledPermissions } = steps.Account.value.permissions;
  // Without that right the key could give its own account the name of a person and read their new mail.
  assert.equal(enabledPermissions.liveDeliveryTest, true);
  assert.deepEqual(steps.ApiKey.value.permissions, { "@type": "Disable", permissions: { liveDeliveryTest: true } });
  assert.deepEqual(disabledPermissions, { impersonate: true, sysAccountDestroy: true });
  assert.deepEqual([steps.ApiKey.reference, steps.ApiKey.filter], ["accounts", "oba-stalwart-accounts"]);
});

test("only the setup reaches the Kubernetes API, for the one Secret with the key", () => {
  const text = manifest(accounts);
  const role = documents(text).find((document) => document.includes("\nkind: Role\n"));
  assert.match(role, /rules:\n {2}- apiGroups: \[""\]\n {4}resources: \[secrets\]\n {4}resourceNames: \[oba-stalwart-accounts\]\n {4}verbs: \[get, patch\]\n+$/);
  assert.match(text, /\nautomountServiceAccountToken: false\n/);
  const [setup, server] = text.split(/\n {6}containers:\n/).map((part) => part.includes("mountPath: /var/run/secrets/kubernetes.io/serviceaccount"));
  assert.deepEqual([setup, server], [true, false]);
});

test("the API gets the domains and the key, and starts before the key exists", () => {
  assert.match(deployment("oba-api", ["stalwart.accounts.domains={org-1:a.test}"]), /name: MAIL_ACCOUNT_DOMAINS\n\s+value: "?org-1:a\.test"?\n/);
  const api = deployment("oba-api", accounts);
  assert.match(api, /name: MAIL_ACCOUNT_DOMAINS\n\s+value: "?org-1:sign-in\.test:a\.test"?\n/);
  assert.match(api, /name: STALWART_MANAGEMENT_API_KEY\n\s+valueFrom:\n\s+secretKeyRef:\n\s+key: api-key\n\s+name: oba-stalwart-accounts\n\s+optional: true\n/);
});

test("without mailboxes from Oba there is no account, no key and no access to a Secret", () => {
  const steps = plan([]);
  assert.deepEqual([steps["expire Account"].reference, steps["expire Account"].value], ["-", "oba-accounts"]);
  assert.ok(!("Account" in steps) && !("ApiKey" in steps));
  assert.doesNotMatch(manifest([]), /kind: Role|mountPath: \/var\/run\/secrets/);
  assert.doesNotMatch(deployment("oba-api", []), /MAIL_ACCOUNT_DOMAINS|STALWART_MANAGEMENT_API_KEY/);
});

test("the Mail app knows where the API is, and its own address when it has an Ingress", () => {
  assert.match(deployment("oba-mail", []), /name: API_BASE_URL\n\s+value: http:\/\/oba-api-service/);
  assert.doesNotMatch(deployment("oba-mail", []), /name: AUTH_URL/);
  assert.match(deployment("oba-mail", ["mail.ingress.enabled=true", "mail.ingress.hosts[0].host=mail.a.test"]), /name: AUTH_URL\n\s+value: https:\/\/mail\.a\.test\n/);
});

const role = (values) => plan(values).Role.value.enabledPermissions;

test("everyone who signs in gets the role of a person, without passwords, keys or management", () => {
  const steps = plan([]);
  assert.deepEqual(steps.Authentication.value, { defaultUserRoleIds: { "#person": true }, directoryId: "#sign-in" });
  assert.equal(steps.Role.reference, "person");
  const { acceptedAudiences, claimUsername, issuerUrl, unscopedTokens } = steps.Directory.value;
  assert.deepEqual([acceptedAudiences, claimUsername, issuerUrl, unscopedTokens], [{ stalwart: true }, "email", "https://issuer.test", "reject"]);
  const permissions = Object.keys(steps.Role.value.enabledPermissions);
  for (const needed of ["emailReceive", "jmapEmailGet", "jmapEmailSubmissionCreate", "jmapBlobUpload", "jmapCalendarEventCreate"]) {
    assert.ok(permissions.includes(needed), needed);
  }
  const allowed = /^(authenticate|emailSend|emailReceive|calendar(AlarmsSend|SchedulingSend|SchedulingReceive)|jmap(CoreEcho|Mailbox|Email|Thread|SearchSnippet|Identity|VacationResponse|Blob|Quota|PushSubscription|AddressBook|ContactCard|Principal|Calendar|ParticipantIdentity)\w*)$/;
  assert.deepEqual(permissions.filter((permission) => !allowed.test(permission)), []);
});

test("without mailboxes from Oba, the role opens a mailbox at the first sign-in", () => {
  const { authenticate, emailSend } = role([]);
  assert.deepEqual([authenticate, emailSend], [true, true]);
});

test("with mailboxes from Oba, an account Oba did not open stays shut and still receives", () => {
  const person = role(accounts);
  assert.ok(!("authenticate" in person) && !("emailSend" in person));
  assert.equal(person.emailReceive, true);
  // The key can only grant what its own account holds.
  const { authenticate, emailSend } = plan(accounts).Account.value.permissions.enabledPermissions;
  assert.deepEqual([authenticate, emailSend], [true, true]);
});

test("the limits for other servers do not hold back a signed-in person, who has a limit of their own", () => {
  const { verb, value } = plan(["stalwart.recipientsPerHour=40"]).MtaInboundThrottle;
  // Stalwart's own rules are in the store already, and one that stayed would still count everybody.
  assert.equal(verb, "replace");
  const rules = Object.values(value).map(({ enable, key, match, rate }) => ({ enable, key, match, rate }));
  const hour = 3600000;
  assert.deepEqual(rules, [
    // Without a match: one that looks at the sender would move the check to after the connection.
    { enable: true, key: { remoteIp: true }, match: undefined, rate: { count: 5, period: 1000 } },
    { enable: true, key: { senderDomain: true, rcpt: true }, match: { match: {}, else: "is_empty(authenticated_as)" }, rate: { count: 25, period: hour } },
    { enable: true, key: { authenticatedAs: true }, match: { match: {}, else: "!is_empty(authenticated_as) && !is_empty(rcpt)" }, rate: { count: 40, period: hour } },
  ]);
});

test("a person may write to 300 recipients an hour by default", () => {
  assert.equal(plan([]).MtaInboundThrottle.value.person.rate.count, 300);
});

test("a message has the same limit on every way in, and one person uploads one file at a time", () => {
  const { MtaStageData, Email, Jmap, SpamSettings } = plan(["stalwart.spamScore=7"]);
  assert.equal(Email.value.maxMessageSize, Number(MtaStageData.value.maxMessageSize.else));
  assert.equal(Jmap.value.maxUploadSize, Email.value.maxMessageSize);
  assert.equal(Jmap.value.maxConcurrentUploads, 1);
  assert.equal(SpamSettings.value.scoreSpam, 7);
});
