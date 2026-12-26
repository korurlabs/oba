import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { NextRequest } from "next/server";
import { sanitizeCallbackUrl } from "./callback-url";

let session: { user?: { name: string }; error?: string } | null;
let signIns: { provider: string; redirectTo: string }[];

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualAuth = { ...(await import("./index")) };
mock.module("./index", () => ({
  ...actualAuth,
  sanitizeCallbackUrl,
  auth: async () => session,
  signIn: async (provider: string, options: { redirectTo: string }) => {
    signIns.push({ provider, redirectTo: options.redirectTo });
    return new Response(null, { status: 302 });
  },
}));
afterAll(() => {
  mock.module("./index", () => actualAuth);
});

const { GET } = await import("./login-route");

const PUBLIC_ORIGIN = "https://drive.korur.com";
// What a route handler sees behind the ingress: the address the server listens on.
const INTERNAL_ORIGIN = "https://0.0.0.0:8080";

function login(params: Record<string, string> = {}): Promise<Response> {
  return GET(new NextRequest(`${INTERNAL_ORIGIN}/api/auth/login?${new URLSearchParams(params)}`));
}

const previousAuthUrl = process.env.AUTH_URL;

beforeEach(() => {
  process.env.AUTH_URL = PUBLIC_ORIGIN;
  session = { user: { name: "Ada" } };
  signIns = [];
});
afterEach(() => {
  if (previousAuthUrl === undefined) delete process.env.AUTH_URL;
  else process.env.AUTH_URL = previousAuthUrl;
});

const FOREIGN_CALLBACK_URLS = [
  "https://evil.example/",
  "https://korur.com.evil.example/",
  "https://drive.korur.com@evil.example/",
  "//evil.example",
  "/\\evil.example",
  "/\t/evil.example",
  "javascript://localhost/%0aalert(1)",
  // The internal address is no more trusted than any other foreign one.
  `${INTERNAL_ORIGIN}/files`,
];

describe("login route for a signed-in user", () => {
  test("without a callbackUrl goes to the public home", async () => {
    const response = await login();

    expect(response.headers.get("location")).toBe(`${PUBLIC_ORIGIN}/`);
    expect(signIns).toEqual([]);
  });

  test("resolves a path against the public address", async () => {
    const response = await login({ callbackUrl: "/files?folder=1" });

    expect(response.headers.get("location")).toBe(`${PUBLIC_ORIGIN}/files?folder=1`);
  });

  test("keeps a trusted absolute callbackUrl of another app", async () => {
    const response = await login({ callbackUrl: "https://mail.korur.com/later" });

    expect(response.headers.get("location")).toBe("https://mail.korur.com/later");
  });

  test.each(FOREIGN_CALLBACK_URLS)(
    "sends the refused callbackUrl %p to the public home",
    async (callbackUrl) => {
      const response = await login({ callbackUrl });

      expect(response.headers.get("location")).toBe(`${PUBLIC_ORIGIN}/`);
    }
  );

  test("falls back to the request origin without an AUTH_URL", async () => {
    delete process.env.AUTH_URL;
    const response = await login({ callbackUrl: "/files" });

    expect(response.headers.get("location")).toBe(`${INTERNAL_ORIGIN}/files`);
  });
});

describe("login route for a signed-out user", () => {
  test("shows a failed sign-in on the public home instead of starting another", async () => {
    session = null;
    const response = await login({
      error: "OAuthCallbackError",
      callbackUrl: "https://evil.example/",
    });

    expect(response.headers.get("location")).toBe(`${PUBLIC_ORIGIN}/?error=OAuthCallbackError`);
    expect(signIns).toEqual([]);
  });

  test.each(FOREIGN_CALLBACK_URLS)(
    "never hands the refused callbackUrl %p to the sign-in",
    async (callbackUrl) => {
      session = null;
      await login({ callbackUrl });

      expect(signIns).toEqual([{ provider: "keycloak", redirectTo: "/" }]);
    }
  );
});
