import { describe, expect, test } from "bun:test";
import { NextRequest, type NextFetchEvent } from "next/server";

// Read when the proxy loads: Auth.js refuses to run without a login server and a secret.
Object.assign(process.env, {
  AUTH_SECRET: "test-secret-that-signs-nothing-real",
  AUTH_KEYCLOAK_ISSUER: "https://login.example/realms/x",
});
const { default: proxy, config } = await import("./proxy");

// The matcher holds no path parameters, so it is the regular expression Next
// compiles it to. Next's own matcher helper is not used: loading it patches
// `console.error` for every later test file in the process.
const matcher = new RegExp(`^${config.matcher}$`);
const runsOn = (path: string) => matcher.test(path);

describe("mail proxy matcher", () => {
  test("runs on page paths, so every mail page needs a session", () => {
    expect(runsOn("/")).toBe(true);
    expect(runsOn("/inbox")).toBe(true);
    expect(runsOn("/tr/calendar")).toBe(true);
  });

  test("runs on an address with a dot, which can still show a page", () => {
    for (const path of [
      "/en/inbox.x",
      "/en/calendar.x",
      "/inbox.x",
      "/x.y",
      "/a/icon.svg",
      "/icon.svg.x",
    ]) {
      expect(runsOn(path)).toBe(true);
    }
  });

  test("skips the API, Next assets and files", () => {
    expect(runsOn("/api/auth/login")).toBe(false);
    expect(runsOn("/_next/static/chunks/main.js")).toBe(false);
    expect(runsOn("/api/oba/mail/messages/a.b")).toBe(false);
    expect(runsOn("/_next/static/media/font.woff2")).toBe(false);
    expect(runsOn("/icon.svg")).toBe(false);
    expect(runsOn("/favicon.ico")).toBe(false);
  });
});

describe("mail proxy content security policy", () => {
  const visit = async (path: string) => {
    const request = new NextRequest(`http://localhost:3022${path}`, {
      headers: { "x-nonce": "from-the-client" },
    });
    return (await proxy(request, {} as NextFetchEvent))!;
  };

  test("a page gets the policy, and Next.js gets the same nonce", async () => {
    const { headers } = await visit("/");
    const policy = headers.get("content-security-policy")!;
    const nonce = headers.get("x-middleware-request-x-nonce")!;
    expect(nonce).not.toBe("from-the-client");
    expect(policy).toContain(`'nonce-${nonce}'`);
    expect(headers.get("x-middleware-request-content-security-policy")).toBe(policy);
  });

  test("a redirect to sign-in carries the policy too", async () => {
    const { headers } = await visit("/inbox");
    expect(headers.get("location")).toContain("/api/auth/login");
    expect(headers.get("content-security-policy")).toContain("frame-ancestors 'none'");
  });
});
