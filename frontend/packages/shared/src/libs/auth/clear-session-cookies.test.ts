import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";

let deletions: { name: string; domain?: string }[];

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualHeaders = { ...(await import("next/headers")) };
mock.module("next/headers", () => ({
  ...actualHeaders,
  cookies: async () => ({
    set: (name: string, _value: string, options: { domain?: string }) =>
      deletions.push({ name, domain: options.domain }),
  }),
}));
afterAll(() => {
  mock.module("next/headers", () => actualHeaders);
});

const { clearSessionCookies } = await import("./clear-session-cookies");

const KEYS = ["AUTH_URL", "OBA_AUTH_SESSION"] as const;
let previous: (string | undefined)[];

beforeEach(() => {
  deletions = [];
  previous = KEYS.map((key) => process.env[key]);
});
afterEach(() => {
  KEYS.forEach((key, index) => {
    if (previous[index] === undefined) delete process.env[key];
    else process.env[key] = previous[index];
  });
});

describe("clearSessionCookies", () => {
  test("in Mail expires only Mail's own cookie, so the other apps stay signed in", async () => {
    process.env.AUTH_URL = "https://mail.korur.com";
    process.env.OBA_AUTH_SESSION = "mail";
    await clearSessionCookies();

    expect(deletions).toHaveLength(13);
    expect(deletions.every(({ name }) => name.startsWith("__Host-oba-mail.session-token"))).toBe(true);
    expect(deletions.every(({ domain }) => domain === undefined)).toBe(true);
  });

  test("in the other apps expires the shared cookie on the host and on the parent domain", async () => {
    process.env.AUTH_URL = "https://kazan.korur.com";
    delete process.env.OBA_AUTH_SESSION;
    await clearSessionCookies();

    expect(deletions).toHaveLength(26);
    expect(deletions.every(({ name }) => name.startsWith("__Secure-authjs.session-token"))).toBe(true);
    expect(deletions.filter(({ domain }) => domain === ".korur.com")).toHaveLength(13);
  });
});
