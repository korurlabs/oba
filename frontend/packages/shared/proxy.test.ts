import { afterAll, beforeEach, describe, expect, test } from "bun:test";
import { encode } from "next-auth/jwt";
import { NextRequest, type NextFetchEvent } from "next/server";

const PUBLIC = "https://drive.ayvora.example";
const COOKIE = "__Secure-authjs.session-token";
const SECRET = "test-secret-that-signs-nothing-real";
const AUTH_ENV = {
  AUTH_URL: PUBLIC,
  AUTH_SECRET: SECRET,
  AUTH_KEYCLOAK_ISSUER: "https://login.ayvora.example/realms/x",
};

// Read when the proxy loads, so it is set before that and put back afterwards.
const before = Object.fromEntries(Object.keys(AUTH_ENV).map((key) => [key, process.env[key]]));
Object.assign(process.env, AUTH_ENV);
const { proxy } = await import("./proxy");
const { LOCALE_COOKIE_NAME } = await import("./src/libs/i18n/routing");
const run = proxy({
  publicRoutes: ["/"],
  loginPath: "/api/auth/login",
  authErrorPath: "/",
});

beforeEach(() => {
  process.env.AUTH_URL = PUBLIC;
});
afterAll(() => {
  for (const [key, value] of Object.entries(before)) {
    if (value === undefined) delete process.env[key];
    else process.env[key] = value;
  }
});

const sessionCookie = `${COOKIE}=${await encode({
  secret: SECRET,
  salt: COOKIE,
  token: {
    accessToken: "access",
    refreshToken: "refresh",
    expiresAt: Math.floor(Date.now() / 1000) + 300,
    email: "mert@ayvora.example",
  },
})}`;

/**
 * A request as Next.js hands it to the proxy: the URL has the address the
 * server listens on, and only the headers say what the browser asked for.
 */
async function visit(
  path: string,
  {
    server = "https://0.0.0.0:8080",
    host = "drive.ayvora.example",
    cookies = [sessionCookie],
    language = "en",
  }: { server?: string; host?: string; cookies?: string[]; language?: string } = {}
): Promise<Response> {
  const request = new NextRequest(`${server}${path}`, {
    headers: {
      host,
      "x-forwarded-host": host,
      "x-forwarded-proto": new URL(server).protocol.slice(0, -1),
      "accept-language": language,
      cookie: cookies.join("; "),
    },
  });
  return (await run(request, {} as NextFetchEvent))!;
}

const rewriteOf = (response: Response) => response.headers.get("x-middleware-rewrite");

describe("the rewrite to the page of a language", () => {
  // Next.js fetches a rewrite to any origin but the request's own over the network.
  test.each([
    ["behind the ingress", "https://0.0.0.0:8080", "drive.ayvora.example"],
    ["behind a proxy that speaks http", "http://0.0.0.0:8080", "drive.ayvora.example"],
    ["bound to the name of the pod", "https://oba-drive-7d9f:8080", "drive.ayvora.example"],
    ["opened on localhost", "http://0.0.0.0:3022", "localhost:3022"],
    ["in development", "http://localhost:3022", "localhost:3022"],
  ])("stays on the server's own origin %s", async (_name, server, host) => {
    for (const path of ["/", "/documents"]) {
      const target = rewriteOf(await visit(path, { server, host }));
      expect(target).toBe(`${server}/en${path === "/" ? "" : path}`);
    }
  });

  test("keeps the query", async () => {
    const target = new URL(rewriteOf(await visit("/documents?q=a%20b&page=2"))!);
    expect([...target.searchParams]).toEqual([
      ["q", "a b"],
      ["page", "2"],
    ]);
  });

  test("follows the language cookie first, then Accept-Language", async () => {
    const cookies = [sessionCookie, `${LOCALE_COOKIE_NAME}=tr`];
    expect(new URL(rewriteOf(await visit("/documents", { language: "nl" }))!).pathname).toBe(
      "/nl/documents"
    );
    expect(
      new URL(rewriteOf(await visit("/documents", { language: "nl", cookies }))!).pathname
    ).toBe("/tr/documents");
  });

  test("still stores the session that was read", async () => {
    const { headers } = await visit("/documents");
    expect(headers.getSetCookie().some((value) => value.startsWith(COOKIE))).toBe(true);
  });
});

describe("a path that names its language", () => {
  test("in the user's own language is served, so it cannot loop", async () => {
    const response = await visit("/en/documents");
    expect([response.status, rewriteOf(response)]).toEqual([200, null]);
  });

  test("in another language goes to the plain path and is remembered", async () => {
    const response = await visit("/nl/documents");
    expect(response.status).toBe(307);
    // On the server's own origin Next.js makes the address relative for the browser.
    expect(response.headers.get("location")).toBe("https://0.0.0.0:8080/documents");
    expect(
      response.headers.getSetCookie().some((value) => value.startsWith(`${LOCALE_COOKIE_NAME}=nl`))
    ).toBe(true);
  });
});

test("sign-in starts and ends on the public address", async () => {
  const response = await visit("/documents?page=2", { cookies: [] });
  const target = new URL(response.headers.get("location")!);
  expect(target.origin + target.pathname).toBe(`${PUBLIC}/api/auth/login`);
  expect(target.searchParams.get("callbackUrl")).toBe(`${PUBLIC}/documents?page=2`);
});
