import { afterEach, beforeEach, expect, spyOn, test } from "bun:test";
import type { JWT } from "next-auth/jwt";
import { refreshAccessToken } from "./token-refresh";
import { AuthError } from "./types";

const ENV = {
  AUTH_KEYCLOAK_ISSUER: "https://keycloak.example/realms/sensey",
  AUTH_KEYCLOAK_ID: "oba-mail",
  AUTH_KEYCLOAK_SECRET: "mail-client-secret",
};
const KEYS = Object.keys(ENV) as (keyof typeof ENV)[];
let previous: (string | undefined)[];

beforeEach(() => {
  previous = KEYS.map((key) => process.env[key]);
  Object.assign(process.env, ENV);
});
afterEach(() => {
  KEYS.forEach((key, index) => {
    if (previous[index] === undefined) delete process.env[key];
    else process.env[key] = previous[index];
  });
});

test("renews the token with the app's own client and keeps the scopes it was issued with", async () => {
  const fetchSpy = spyOn(globalThis, "fetch").mockImplementation((async () =>
    Response.json({ access_token: "access-2", refresh_token: "refresh-2", expires_in: 300 })) as unknown as typeof fetch);
  try {
    const token = await refreshAccessToken({ refreshToken: "refresh-1", email: "a@korur.com" } as JWT);

    expect(token).toMatchObject({ accessToken: "access-2", refreshToken: "refresh-2", email: "a@korur.com" });
    const [url, init] = fetchSpy.mock.calls[0]!;
    expect(String(url)).toBe("https://keycloak.example/realms/sensey/protocol/openid-connect/token");
    // No scope parameter: Keycloak then renews every scope of the sign-in.
    expect(Object.fromEntries(init?.body as URLSearchParams)).toEqual({
      grant_type: "refresh_token",
      client_id: "oba-mail",
      client_secret: "mail-client-secret",
      refresh_token: "refresh-1",
    });
  } finally {
    fetchSpy.mockRestore();
  }
});

test("a refused refresh drops the tokens and logs none of them", async () => {
  const fetchSpy = spyOn(globalThis, "fetch").mockImplementation((async () =>
    Response.json({ error: "invalid_grant" }, { status: 400 })) as unknown as typeof fetch);
  const errorSpy = spyOn(console, "error").mockImplementation(() => {});
  try {
    const token = await refreshAccessToken({ refreshToken: "refresh-dead", accessToken: "access-old" } as JWT);

    expect(token.error).toBe(AuthError.REFRESH_TOKEN_ERROR);
    expect(token.accessToken).toBeUndefined();
    expect(token.refreshToken).toBeUndefined();
    const logged = JSON.stringify(errorSpy.mock.calls);
    expect(logged).toContain("status=400");
    for (const secret of ["refresh-dead", "access-old", "mail-client-secret"]) expect(logged).not.toContain(secret);
  } finally {
    fetchSpy.mockRestore();
    errorSpy.mockRestore();
  }
});
