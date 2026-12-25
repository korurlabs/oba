// Stands in for the Stalwart binary in recovery mode: answers the JMAP calls of the setup from a state that the test
// gives, and writes down every call.
const { appendFileSync, readFileSync } = require("node:fs");
const { createServer } = require("node:http");

const state = JSON.parse(readFileSync(process.env.TEST_STATE, "utf8"));
if (state.dies) process.exit(3);

function answer([method, args, id]) {
  const [type, verb] = method.slice(2).split("/");
  if (state.refuses === type && verb === "set") return [method, { notUpdated: { singleton: { type: "forbidden" } } }, id];
  if (verb === "query") return [method, { ids: state.ids?.[type] ?? [] }, id];
  if (verb === "get") return [method, { list: state.objects?.[type] ?? [] }, id];
  if (args.create?.new) return [method, { created: { new: state.withoutId ? {} : { secret: "new-key", id: `new-${type}` } } }, id];
  return [method, { updated: {} }, id];
}

const server = createServer((request, response) => {
  if (request.url === "/healthz/live") return response.end();
  if (request.url === "/jmap/session") {
    const { status, username } = state.session;
    if (!status) return request.destroy();
    return response.writeHead(status).end(JSON.stringify({ username }));
  }
  let body = "";
  request.on("data", (part) => (body += part));
  request.on("end", () => {
    const calls = JSON.parse(body).methodCalls;
    for (const call of calls) appendFileSync(process.env.TEST_CALLS, `${JSON.stringify(call)}\n`);
    response.end(JSON.stringify({ methodResponses: calls.map(answer) }));
  });
});
server.listen(Number(process.env.STALWART_RECOVERY_MODE_PORT), "127.0.0.1");
process.on("SIGTERM", () => process.exit(0));
