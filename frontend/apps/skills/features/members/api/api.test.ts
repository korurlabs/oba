import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";

const calls: string[] = [];
let rows: unknown = [];

// A copy, not the namespace: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mock back for the files that run later.
const actualClient = { ...(await import("@/lib/api/client")) };

mock.module("@/lib/api/client", () => ({
  api: {
    get: async (url: string) => {
      calls.push(url);
      return { data: { success: true, data: rows } };
    },
  },
}));

afterAll(() => {
  mock.module("@/lib/api/client", () => actualClient);
});

const { listAppAccess } = await import(".");

beforeEach(() => {
  calls.length = 0;
  rows = [];
});

describe("listAppAccess", () => {
  test("reads the organization's app access and keeps only the user, name and apps", async () => {
    rows = [{ userId: "user-1", fullName: "Ada Example", role: "MEMBER", apps: ["KAZAN", "SKILLS"] }];
    const result = await listAppAccess("a/b");
    expect(calls).toEqual(["/organizations/a%2Fb/app-grants/app-access"]);
    expect(result.success).toBe(true);
    expect(result.data).toEqual([
      { userId: "user-1", fullName: "Ada Example", apps: ["KAZAN", "SKILLS"] },
    ]);
  });

  test("accepts an app and a role that Skills does not know", async () => {
    rows = [
      { userId: "user-1", fullName: "Ada Example", role: "SOME_NEW_ROLE", apps: ["SOME_NEW_APP"] },
    ];
    expect((await listAppAccess("org-1")).data).toEqual([
      { userId: "user-1", fullName: "Ada Example", apps: ["SOME_NEW_APP"] },
    ]);
  });

  test("keeps a member who may open no app", async () => {
    rows = [{ userId: "user-1", fullName: "Ada Example", role: "GUEST", apps: [] }];
    expect((await listAppAccess("org-1")).data).toEqual([
      { userId: "user-1", fullName: "Ada Example", apps: [] },
    ]);
  });

  test("refuses a row without a user id", async () => {
    rows = [{ fullName: "Ada Example", role: "MEMBER", apps: ["SKILLS"] }];
    await expect(listAppAccess("org-1")).rejects.toThrow("userId");
  });
});
