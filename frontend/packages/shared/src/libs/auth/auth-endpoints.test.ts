import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { NextRequest } from "next/server";

// The callback address is followed through the endpoints of Auth.js itself, with
// Keycloak's token and userinfo endpoints and the users API replaced.
const BASE = "https://drive.korur.com";
const ISSUER = "https://login.example.org/realms/oba";
const CLIENT_ID = "oba-test";
const CALLBACK_URL_COOKIE = "__Secure-authjs.callback-url";

const ENV = {
  AUTH_URL: BASE,
  AUTH_SECRET: "test-secret",
  AUTH_KEYCLOAK_ISSUER: ISSUER,
  AUTH_KEYCLOAK_ID: CLIENT_ID,
  AUTH_KEYCLOAK_SECRET: "test-secret",
};
const previousEnv = Object.keys(ENV).map((key) => [key, process.env[key]] as const);
Object.assign(process.env, ENV);

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualUsersApi = { ...(await import("../../features/users/api")) };
const user = {
  success: true,
  message: "ok",
  data: { email: "ada@korur.com", userStatus: "ACTIVE" },
};
mock.module("../../features/users/api", () => ({
  ...actualUsersApi,
  usersApi: { ...actualUsersApi.usersApi, getMe: async () => user, syncMe: async () => user },
}));

const actualFetch = globalThis.fetch;
let nonce: string | undefined;

function idToken(): string {
  const now = Math.floor(Date.now() / 1000);
  const encode = (part: object): string => Buffer.from(JSON.stringify(part)).toString("base64url");
  const claims = { iss: ISSUER, aud: CLIENT_ID, sub: "user-1", iat: now, exp: now + 300, nonce };
  return `${encode({ alg: "RS256", typ: "JWT" })}.${encode(claims)}.${encode({})}`;
}

globalThis.fetch = (async (input: RequestInfo | URL) => {
  const url = input instanceof Request ? input.url : String(input);
  if (url.endsWith("/token")) {
    return Response.json({
      access_token: "access",
      token_type: "bearer",
      expires_in: 300,
      id_token: idToken(),
    });
  }
  if (url.endsWith("/userinfo")) return Response.json({ sub: "user-1", email: "ada@korur.com" });
  if (url.includes("/logout?")) return new Response(null, { status: 204 });
  throw new Error(`Unexpected request: ${url}`);
}) as typeof fetch;

afterAll(() => {
  globalThis.fetch = actualFetch;
  mock.module("../../features/users/api", () => actualUsersApi);
  for (const [key, value] of previousEnv) {
    if (value === undefined) delete process.env[key];
    else process.env[key] = value;
  }
});

const { handlers } = await import("./index");

let jar: Map<string, string>;
beforeEach(() => {
  jar = new Map();
  nonce = undefined;
});

/** Sends a request with the cookies of the jar and keeps the ones of the answer, as a browser does. */
async function send(path: string, form?: Record<string, string>): Promise<Response> {
  const headers = { cookie: [...jar].map(([name, value]) => `${name}=${value}`).join("; ") };
  const request = form
    ? new NextRequest(`${BASE}${path}`, {
        method: "POST",
        headers,
        body: new URLSearchParams(form),
      })
    : new NextRequest(`${BASE}${path}`, { headers });
  const response = await (form ? handlers.POST(request) : handlers.GET(request));
  for (const cookie of response.headers.getSetCookie()) {
    const [, name, value] = /^([^=]+)=([^;]*)/.exec(cookie) ?? [];
    if (name) jar.set(name, value ?? "");
  }
  return response;
}

function callbackUrlCookie(): string {
  return decodeURIComponent(jar.get(CALLBACK_URL_COOKIE) ?? "");
}

function query(callbackUrl: string): string {
  return new URLSearchParams({ callbackUrl }).toString();
}

async function csrfToken(): Promise<string> {
  return (await (await send("/api/auth/csrf")).json()).csrfToken;
}

/** Starts a sign-in and returns the path Keycloak sends the browser back to. */
async function startSignIn(form: Record<string, string>): Promise<string> {
  const response = await send("/api/auth/signin/keycloak", {
    csrfToken: await csrfToken(),
    ...form,
  });
  const keycloak = new URL(response.headers.get("location") ?? "");
  expect(keycloak.href).toStartWith(`${ISSUER}/protocol/openid-connect/auth`);
  nonce = keycloak.searchParams.get("nonce") ?? undefined;
  const params = new URLSearchParams({ code: "code-1" });
  const state = keycloak.searchParams.get("state");
  if (state) params.set("state", state);
  return `/api/auth/callback/keycloak?${params}`;
}

const CASES: [callbackUrl: string, expected: string][] = [
  ["/files?folder=1", `${BASE}/files?folder=1`],
  [`${BASE}/files`, `${BASE}/files`],
  ["https://mail.korur.com/later", "https://mail.korur.com/later"],
  ["http://localhost:3002/home", "http://localhost:3002/home"],
  ["http://mail.korur.com/later", BASE],
  ["https://example.com/", BASE],
  ["//example.com/", BASE],
  ["/\t/example.com/", BASE],
  ["https://korur.com@example.com/", BASE],
  ["http://localhost:1@example.com/", BASE],
];

describe("callbackUrl at the Auth.js endpoints", () => {
  test.each(CASES)("a read with %p stores %p", async (callbackUrl, expected) => {
    await send(`/api/auth/session?${query(callbackUrl)}`);

    expect(callbackUrlCookie()).toBe(expected);
  });

  test.each(CASES)("the sign-in page with %p passes on %p", async (callbackUrl, expected) => {
    const response = await send(`/api/auth/signin?${query(callbackUrl)}`);

    const login = new URL(response.headers.get("location") ?? "", BASE);
    expect(login.pathname).toBe("/api/auth/login");
    expect(login.searchParams.get("callbackUrl")).toBe(expected);
  });

  test.each(CASES)("a sign-in with %p ends at %p", async (callbackUrl, expected) => {
    const response = await send(await startSignIn({ callbackUrl }));

    expect(jar.has("__Secure-authjs.session-token")).toBe(true);
    expect(response.headers.get("location")).toBe(expected);
  });

  test.each(CASES)(
    "a sign-in during which %p is stored ends at %p",
    async (callbackUrl, expected) => {
      const callback = await startSignIn({ callbackUrl: "/" });
      jar.set(CALLBACK_URL_COOKIE, encodeURIComponent(callbackUrl));

      expect((await send(callback)).headers.get("location")).toBe(expected);
    }
  );

  test.each(CASES)("a sign-out with %p ends at %p", async (callbackUrl, expected) => {
    const response = await send("/api/auth/signout", { csrfToken: await csrfToken(), callbackUrl });

    expect(response.headers.get("location")).toBe(expected);
  });

  test.each(CASES)("a sign-out with %p in the cookie ends at %p", async (callbackUrl, expected) => {
    const token = await csrfToken();
    jar.set(CALLBACK_URL_COOKIE, encodeURIComponent(callbackUrl));

    const response = await send("/api/auth/signout", { csrfToken: token });
    expect(response.headers.get("location")).toBe(expected);
  });
});
