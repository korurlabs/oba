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

const postgresql = ["stalwart.postgresql.host=db.test", "stalwart.postgresql.existingSecret=s"];
const azure = ["type=azure", "azure.storageAccount=a", "azure.container=c"].map((value) => `stalwart.blobStore.${value}`);
const s3 = ["type=s3", "existingSecret=s", "s3.url=https://s3.test", "s3.bucket=b"].map((value) => `stalwart.blobStore.${value}`);
const without = (values, key) => values.filter((value) => !value.includes(key));

const accepted = {
  "the smallest set": [],
  "a PostgreSQL database": postgresql,
  "a container in Azure": azure,
  "a bucket in S3": s3,
  "a relay without a password": ["stalwart.outgoing=relay", "stalwart.relay.host=r.test"],
  "a relay with a password": ["host=r.test", "username=u", "existingSecret=s"].map((value) => `stalwart.relay.${value}`).concat("stalwart.outgoing=relay"),
  "no outgoing mail": ["stalwart.outgoing=none"],
  "mailboxes from Oba": ["stalwart.accounts.domains={org-1:a.test}"],
  "mailboxes on another domain than the sign-in": ["stalwart.accounts.domains={org-1:sign-in.test:a.test}"],
};

const refused = [
  [["stalwart.oidc.audience="], "stalwart.oidc.audience is empty"],
  [["stalwart.oidc.usernameClaim="], "stalwart.oidc.usernameClaim is empty"],
  [["stalwart.spamScore="], "stalwart.spamScore is empty"],
  [["stalwart.outgoing=smarthost"], "stalwart.outgoing is direct, relay or none"],
  [["stalwart.relay.username=u"], "stalwart.relay is set, but stalwart.outgoing is not relay"],
  [["stalwart.relay.host=r.test"], "stalwart.relay is set, but stalwart.outgoing is not relay"],
  [["stalwart.outgoing=relay"], "stalwart.outgoing relay needs stalwart.relay.host"],
  [["stalwart.outgoing=relay", "stalwart.relay.host=r.test", "stalwart.relay.username=u"], "stalwart.relay.username needs stalwart.relay.existingSecret"],
  [["stalwart.outgoing=relay", "stalwart.relay.host=r.test", "stalwart.relay.existingSecret=s"], "stalwart.relay.existingSecret needs stalwart.relay.username"],
  [["stalwart.accounts.domains={a.test}"], '"a.test" is not organizationId:emailDomain'],
  [["stalwart.accounts.domains={org-1:}"], '"org-1:" is not organizationId:emailDomain'],
  [["stalwart.accounts.domains={org-1:a.test:}"], '"org-1:a.test:" is not organizationId:emailDomain'],
  [["stalwart.accounts.domains={org-1:other.test}"], 'the mail domain of "org-1:other.test" is not in stalwart.domains'],
  [["stalwart.accounts.domains={org-1:a.test:other.test}"], "is not in stalwart.domains"],
  [["stalwart.domains=null", "stalwart.accounts.domains={org-1:a.test}"], "stalwart.accounts.domains needs stalwart.domains"],
  [without(postgresql, "existingSecret"), "stalwart.postgresql.host needs stalwart.postgresql.existingSecret"],
  [without(postgresql, "host"), "stalwart.postgresql.host is empty"],
  [[...postgresql, "stalwart.postgresql.database="], "stalwart.postgresql.database is empty"],
  [[...postgresql, "stalwart.postgresql.username="], "stalwart.postgresql.username is empty"],
  [without(azure, "storageAccount"), "needs stalwart.blobStore.azure.storageAccount"],
  [without(azure, "container"), "needs stalwart.blobStore.azure.container"],
  [without(s3, "existingSecret"), "needs stalwart.blobStore.existingSecret"],
  [without(s3, "s3.url"), "needs stalwart.blobStore.s3.url"],
  [without(s3, "s3.bucket"), "needs stalwart.blobStore.s3.bucket"],
  [without(azure, "type"), "stalwart.blobStore.type is empty"],
  [without(s3, "type"), "stalwart.blobStore.type is empty"],
  [["stalwart.blobStore.type=gcs"], "stalwart.blobStore.type is empty, azure or s3"],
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
