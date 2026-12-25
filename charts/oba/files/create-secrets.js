// Creates each Secret named in SECRETS unless it exists. Runs in the cluster,
// because a value generated while the chart renders would change on every render
// that cannot read the cluster (Argo CD, helm template). SECRETS maps a Secret
// name to its keys; every key gets its own 256 random bits. No value is printed.
const { randomBytes } = require("node:crypto");
const { readFileSync } = require("node:fs");
const { request } = require("node:https");

const account = "/var/run/secrets/kubernetes.io/serviceaccount";
const token = readFileSync(`${account}/token`, "utf8").trim();
const namespace = readFileSync(`${account}/namespace`, "utf8").trim();
const ca = readFileSync(`${account}/ca.crt`);

function create(name, keys) {
  const body = JSON.stringify({
    apiVersion: "v1",
    kind: "Secret",
    // No instance label: Argo CD tracks objects by it and would prune a Secret
    // that is not in the chart's output.
    metadata: { name, labels: { "app.kubernetes.io/part-of": "oba" } },
    type: "Opaque",
    stringData: Object.fromEntries(keys.map((key) => [key, randomBytes(32).toString("hex")])),
  });
  return new Promise((resolve, reject) => {
    const call = request(
      {
        host: process.env.KUBERNETES_SERVICE_HOST,
        port: process.env.KUBERNETES_SERVICE_PORT,
        path: `/api/v1/namespaces/${namespace}/secrets`,
        method: "POST",
        ca,
        timeout: 15000,
        headers: {
          Authorization: `Bearer ${token}`,
          "Content-Type": "application/json",
          "Content-Length": Buffer.byteLength(body),
        },
      },
      (response) => {
        // The status decides. The end of the body never comes when the connection is cut.
        response.resume();
        if (response.statusCode === 201) resolve(`Created Secret ${name}.`);
        else if (response.statusCode === 409) resolve(`Secret ${name} exists and is kept.`);
        else reject(new Error(`Creating Secret ${name} was answered ${response.statusCode}.`));
      },
    );
    call.on("timeout", () => call.destroy(new Error("The Kubernetes API did not answer in 15 seconds.")));
    call.on("error", reject);
    call.end(body);
  });
}

async function main() {
  // Stays 1 on an error, and when Node.js ends because a promise can never settle.
  process.exitCode = 1;
  for (const [name, keys] of Object.entries(JSON.parse(process.env.SECRETS))) {
    console.log(await create(name, keys));
  }
  process.exitCode = 0;
}

main().catch((error) => console.error(error.message));
