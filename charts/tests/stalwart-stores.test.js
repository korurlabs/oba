// A changed value must never look like lost mail: the setup stops on a data store that is empty and on a blob store
// that does not hold the messages, unless stalwart.newStore names it.
const assert = require("node:assert/strict");
const { test } = require("node:test");
const { setup } = require("./fixtures/setup.js");

const used = { ids: { Domain: ["d1"] }, objects: { BlobStore: [{ "@type": "S3", bucket: "mail", region: { url: "https://s3.test" } }] } };
const store = (reference, newStore = "none") => `guard Domain ${reference} ${newStore} {}`;
const blobs = (bucket, newStore = "none") => `guard BlobStore ${bucket} ${newStore} {"@type":"S3","bucket":"${bucket}","url":"https://s3.test"}`;

test("starts on the stores that hold the mail", () => {
  const { status, output } = setup([store("volume"), blobs("mail")], used);
  assert.equal(status, 0, output);
});

test("stops on an empty data store that is not named", () => {
  const { status, output } = setup([store("db/stalwart", "volume")]);
  assert.equal(status, 1);
  assert.match(output, /the data store db\/stalwart is empty/);
});

test("starts on an empty data store that is named, with any blob store", () => {
  const { status, output } = setup([store("volume", "volume"), blobs("mail", "volume")]);
  assert.equal(status, 0, output);
});

test("stops on another blob store than the one with the messages", () => {
  const { status, output } = setup([store("volume"), blobs("other")], used);
  assert.equal(status, 1);
  assert.match(output, /the messages are not in the blob store other/);
});

test("takes another blob store that is named", () => {
  const { status, output } = setup([store("volume"), blobs("other", "other")], used);
  assert.equal(status, 0, output);
});

test("stops on a step with an empty part, before it changes anything", () => {
  const { status, output, calls } = setup([store("volume"), blobs(""), 'set BlobStore - - {"@type":"S3","bucket":""}'], used);
  assert.equal(status, 1);
  assert.match(output, /the step guard BlobStore lacks a part/);
  assert.ok(!calls.some(({ method }) => method === "x:BlobStore/set"));
});
