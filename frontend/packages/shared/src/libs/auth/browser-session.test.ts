import { afterAll, beforeEach, expect, test } from "bun:test";
import type { Session } from "next-auth";
import { withoutAccessToken } from "./browser-session";
import { holdsAccessToken } from "./client-session";
import { recoverSessionAfterUnauthorized, registerSessionRefresher } from "./session-recovery";
import { AuthError } from "./types";

const SESSION_KEY = "OBA_AUTH_SESSION";
const previous = process.env[SESSION_KEY];

beforeEach(() => {
  process.env[SESSION_KEY] = "mail";
});
afterAll(() => {
  if (previous === undefined) delete process.env[SESSION_KEY];
  else process.env[SESSION_KEY] = previous;
});

const session = { user: { email: "a@korur.com" }, expiresAt: 1, accessToken: "secret" };

test("Mail's session reaches the browser without its token, with cookies and status kept", async () => {
  const headers = new Headers({ "content-type": "application/json", "content-length": "99" });
  headers.append("set-cookie", "a=1");
  headers.append("set-cookie", "b=2");
  const response = await withoutAccessToken(new Response(JSON.stringify(session), { status: 201, headers }));

  expect(response.status).toBe(201);
  expect(response.headers.getSetCookie()).toEqual(["a=1", "b=2"]);
  expect(response.headers.has("content-length")).toBe(false);
  expect(await response.json()).toEqual({ user: session.user, expiresAt: 1, tokenOnServer: true });
});

test("a session whose token is gone does not claim to have one", async () => {
  const response = await withoutAccessToken(Response.json({ user: {}, accessToken: null }));
  expect(await response.json()).toEqual({ user: {}, tokenOnServer: false });
});

test("no session stays no session, and a redirect passes untouched", async () => {
  expect(await (await withoutAccessToken(Response.json(null))).json()).toBeNull();
  const redirect = new Response(null, { status: 302, headers: { location: "/inbox" } });
  expect(await withoutAccessToken(redirect)).toBe(redirect);
});

test("every other app gets its session exactly as Auth.js answered it", async () => {
  delete process.env[SESSION_KEY];
  const response = Response.json(session);
  expect(await withoutAccessToken(response)).toBe(response);
  expect(await response.json()).toEqual(session);
});

test("API calls are possible with a token in the browser or on the server, not without one", () => {
  expect(holdsAccessToken({ accessToken: "t" } as Session)).toBe(true);
  expect(holdsAccessToken({ tokenOnServer: true } as Session)).toBe(true);
  expect(holdsAccessToken({ tokenOnServer: false } as Session)).toBe(false);
  expect(holdsAccessToken(null)).toBe(false);
});

test("a renewal the login server refused asks the user to sign in again", async () => {
  registerSessionRefresher(async () =>
    ({ user: {}, tokenOnServer: false, error: AuthError.REFRESH_TOKEN_ERROR }) as unknown as Session
  );
  expect(await recoverSessionAfterUnauthorized()).toBe("expired");
  registerSessionRefresher(null);
});
