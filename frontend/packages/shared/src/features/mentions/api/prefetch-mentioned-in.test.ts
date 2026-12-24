import { afterAll, beforeEach, describe, expect, mock, spyOn, test } from "bun:test";
import { QueryClient } from "@tanstack/react-query";

import { MENTION_KEYS } from "../hooks/query-keys";

// The api function is replaced, so each test decides what the server answers.
let answer: () => Promise<unknown> = async () => ({ success: true, data: [] });

const actualApi = { ...(await import("./index")) };

mock.module("./index", () => ({
  ...actualApi,
  listMentionedIn: async () => answer(),
}));

afterAll(() => {
  mock.module("./index", () => actualApi);
});

const { prefetchMentionedIn } = await import("./prefetch-mentioned-in");

const ORGANIZATION_ID = "org-viewed";
const ID = "11111111-1111-1111-1111-111111111111";
const KEY = MENTION_KEYS.mentionedIn(ORGANIZATION_ID, "DOCUMENT", ID);

describe("prefetchMentionedIn", () => {
  beforeEach(() => {
    answer = async () => ({ success: true, data: [] });
  });

  test("caches the unwrapped list under the key the hook reads", async () => {
    const source = { type: "TICKET", id: "22222222-2222-2222-2222-222222222222" };
    answer = async () => ({ success: true, data: [source] });
    const queryClient = new QueryClient();

    await prefetchMentionedIn(queryClient, ORGANIZATION_ID, "DOCUMENT", ID, "test-page");

    expect(queryClient.getQueryData(KEY)).toEqual([source]);
  });

  test("leaves the cache empty when the request fails, and logs no error object", async () => {
    const error = new Error("Request failed with status code 404", {
      cause: { headers: { Authorization: "Bearer secret" } },
    });
    answer = async () => {
      throw error;
    };
    const queryClient = new QueryClient();
    const log = spyOn(console, "error").mockImplementation(() => {});

    await prefetchMentionedIn(queryClient, ORGANIZATION_ID, "DOCUMENT", ID, "test-page");

    expect(queryClient.getQueryData(KEY)).toBeUndefined();
    expect(log).toHaveBeenCalledTimes(1);
    expect(log.mock.calls[0]).not.toContain(error);
    expect(JSON.stringify(log.mock.calls[0])).not.toContain("Bearer");
    log.mockRestore();
  });

  test("leaves the cache empty when the answer holds no data", async () => {
    answer = async () => ({ success: false, data: null, message: "refused" });
    const queryClient = new QueryClient();
    const log = spyOn(console, "error").mockImplementation(() => {});

    await prefetchMentionedIn(queryClient, ORGANIZATION_ID, "DOCUMENT", ID, "test-page");

    expect(queryClient.getQueryData(KEY)).toBeUndefined();
    log.mockRestore();
  });
});
