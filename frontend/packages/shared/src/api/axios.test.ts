import { afterEach, describe, expect, mock, test } from "bun:test";
import { AxiosError, type AxiosAdapter } from "axios";

mock.module("../libs/auth", () => ({ auth: async () => null }));
const actualSession = { ...(await import("../libs/auth/client-session")) };
mock.module("../libs/auth/client-session", () => ({
  ...actualSession,
  getClientSession: async () => null,
}));

const { createApiClient, isApiError } = await import("./axios");

const setTimeoutOfBun = globalThis.setTimeout;
afterEach(() => {
  globalThis.setTimeout = setTimeoutOfBun;
});

/** A server that fails every request, and how often it was asked. */
function failingServer(status: number) {
  const requests: string[] = [];
  const adapter: AxiosAdapter = async (config) => {
    requests.push(`${config.method} ${config.url}`);
    const response = { status, statusText: "", data: {}, headers: {}, config };
    throw new AxiosError("failed", "ERR_BAD_RESPONSE", config, null, response);
  };
  return { requests, adapter };
}

/** The wait between two tries takes seconds, which a test does not need. */
function skipWaiting(): void {
  globalThis.setTimeout = ((run: () => void) => setTimeoutOfBun(run, 0)) as typeof setTimeout;
}

describe("createApiClient after a 5xx answer", () => {
  test("asks two more times by default", async () => {
    skipWaiting();
    const { requests, adapter } = failingServer(503);
    const client = createApiClient({ baseURL: "https://api.example.test", adapter });
    const error = await client.get("/items").catch((refusal: unknown) => refusal);
    expect(isApiError(error) && error.status).toBe(503);
    expect(requests).toEqual(["get /items", "get /items", "get /items"]);
  });

  test("never repeats a request of a client without retries", async () => {
    const { requests, adapter } = failingServer(502);
    const client = createApiClient({
      baseURL: "https://api.example.test",
      adapter,
      maxRetries: 0,
    });
    const error = await client.post("/messages").catch((refusal: unknown) => refusal);
    expect(isApiError(error) && error.status).toBe(502);
    expect(requests).toEqual(["post /messages"]);
  });
});
