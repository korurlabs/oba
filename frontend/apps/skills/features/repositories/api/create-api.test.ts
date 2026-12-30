import { afterAll, describe, expect, mock, test } from "bun:test";

const calls: { url: string; body: unknown }[] = [];
const answer = { success: true, data: { repository: { id: "r-1" }, release: { number: 1 } } };

// A copy, not the namespace: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mock back for the files that run later.
const actualClient = { ...(await import("@/lib/api/client")) };

mock.module("@/lib/api/client", () => ({
  api: {
    post: async (url: string, body?: unknown) => {
      calls.push({ url, body });
      return { data: answer };
    },
  },
}));

afterAll(() => {
  mock.module("@/lib/api/client", () => actualClient);
});

const repositories = await import(".");

describe("createRepository", () => {
  test("posts the remote and name to /skills/repositories and returns the envelope", async () => {
    const result = await repositories.createRepository({
      remoteUrl: "git@github.com:acme/app.git",
      name: "app",
    });
    expect(calls).toEqual([
      {
        url: "/skills/repositories",
        body: { remoteUrl: "git@github.com:acme/app.git", name: "app" },
      },
    ]);
    expect(result as unknown).toBe(answer);
  });
});
