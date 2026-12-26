import { afterAll, beforeEach, describe, expect, spyOn, test } from "bun:test";
import { encode } from "next-auth/jwt";
import { NextRequest } from "next/server";

// The route runs with the real Auth.js, against stand-ins for Keycloak and the API on local ports.
const ORIGIN = "http://localhost:3022";
const COOKIE = "oba-mail.session-token";
const SECRET = "test-secret-that-signs-nothing-real";
const VALID = "access-valid";
const RENEWED = "access-renewed";

type Seen = { method: string; path: string; headers: Headers; body: string };
let seen: Seen[] = [];
let grants = 0;
let grantStatus = 200;
let answer: (request: Request) => Response | Promise<Response>;

const api = Bun.serve({
  port: 0,
  async fetch(request) {
    const url = new URL(request.url);
    const streamed = url.pathname.endsWith("/stream-up");
    seen.push({
      method: request.method,
      path: url.pathname + url.search,
      headers: request.headers,
      body: streamed ? "" : await request.text(),
    });
    return answer(request);
  },
});
const keycloak = Bun.serve({
  port: 0,
  async fetch() {
    grants++;
    await Bun.sleep(20);
    if (grantStatus !== 200)
      return Response.json({ error: "invalid_grant" }, { status: grantStatus });
    return Response.json({ access_token: RENEWED, refresh_token: "refresh-2", expires_in: 300 });
  },
});

Object.assign(process.env, {
  OBA_AUTH_SESSION: "mail",
  AUTH_URL: ORIGIN,
  AUTH_SECRET: SECRET,
  AUTH_KEYCLOAK_ISSUER: `http://localhost:${keycloak.port}`,
  AUTH_KEYCLOAK_ID: "oba-mail",
  AUTH_KEYCLOAK_SECRET: "client-secret",
  API_BASE_URL: `http://localhost:${api.port}/v1/`,
});
const route = await import("./route");
const authRoute = await import("../../auth/[...nextauth]/route");

const logs = (["log", "warn", "error", "info", "debug"] as const).map((level) =>
  spyOn(console, level).mockImplementation(() => {})
);

afterAll(() => {
  api.stop(true);
  keycloak.stop(true);
  logs.forEach((log) => log.mockRestore());
});
beforeEach(() => {
  seen = [];
  grants = 0;
  grantStatus = 200;
  answer = () => Response.json({ success: true, message: "ok" });
});

const now = () => Math.floor(Date.now() / 1000);

const idToken = (sub: string) =>
  `x.${Buffer.from(JSON.stringify({ sub })).toString("base64url")}.x`;

async function sessionCookie(token: Record<string, unknown> = {}): Promise<string> {
  const value = await encode({
    secret: SECRET,
    salt: COOKIE,
    token: {
      accessToken: VALID,
      refreshToken: "refresh-1",
      expiresAt: now() + 300,
      email: "a@korur.com",
      defaultOrganizationId: "org-1",
      id_token: idToken("u-1"),
      ...token,
    },
  });
  return `${COOKIE}=${value}`;
}

async function call(
  path: string,
  {
    headers = {},
    cookie,
    ...init
  }: {
    headers?: Record<string, string>;
    cookie?: string | null;
    method?: string;
    body?: BodyInit;
  } = {}
): Promise<Response> {
  const sent = new Headers({
    "sec-fetch-site": "same-origin",
    "x-mail-page-user": "u-1",
    ...headers,
  });
  const session = cookie === undefined ? await sessionCookie() : cookie;
  if (session) sent.set("cookie", session);
  const method = (init.method ?? "GET") as "GET";
  const request = new NextRequest(`${ORIGIN}/api/oba${path}`, {
    ...init,
    headers: sent,
    ...(init.body ? { duplex: "half" } : {}),
  });
  return route[method](request);
}

/** Everything of a response the browser can read, or that is stored in it as readable text. */
async function visible(response: Response): Promise<string> {
  return `${JSON.stringify([...response.headers])}${await response.text()}`;
}

describe("who may call", () => {
  test("a request without a session gets 401 and never reaches the API", async () => {
    const response = await call("/users/me", { cookie: null });
    expect(response.status).toBe(401);
    expect(await response.json()).toMatchObject({
      success: false,
      error: { code: "UNAUTHORIZED" },
    });
    expect(seen).toEqual([]);
  });

  test("a session cookie signed with another secret gets 401", async () => {
    expect((await call("/users/me", { cookie: `${COOKIE}=forged` })).status).toBe(401);
    expect(seen).toEqual([]);
  });

  test.each([
    ["another site", { "sec-fetch-site": "cross-site" }],
    ["another Oba app", { "sec-fetch-site": "same-site", origin: "https://kazan.korur.com" }],
    ["an address typed by hand", { "sec-fetch-site": "none" }],
    ["a foreign Origin alone", { "sec-fetch-site": "same-origin", origin: "https://evil.example" }],
    ["a sandboxed frame", { "sec-fetch-site": "same-origin", origin: "null" }],
    ["a script tag", { "sec-fetch-dest": "script" }],
    ["a frame", { "sec-fetch-dest": "iframe" }],
  ])("refuses %s", async (_name, headers) => {
    const response = await call("/users/me", {
      method: "POST",
      headers: headers as Record<string, string>,
    });
    expect(response.status).toBe(403);
    expect(seen).toEqual([]);
  });

  test("refuses a request that does not say where it comes from", async () => {
    const request = new NextRequest(`${ORIGIN}/api/oba/users/me`, {
      headers: { cookie: await sessionCookie() },
    });
    expect((await route.GET(request)).status).toBe(403);
  });

  test("accepts Mail's own origin from a browser without Sec-Fetch-Site", async () => {
    const request = new NextRequest(`${ORIGIN}/api/oba/users/me`, {
      headers: { cookie: await sessionCookie(), origin: ORIGIN },
    });
    expect((await route.GET(request)).status).toBe(200);
  });
});

describe("whose page a request comes from", () => {
  const CHANGES = [
    ["POST", "/mail/messages"],
    ["DELETE", "/mail/messages/1"],
    ["PUT", "/users/me"],
  ] as const;

  test.each(CHANGES)("%s %s of the signed-in user goes through", async (method, path) => {
    const response = await call(path, { method, headers: { "x-mail-page-user": "u-1" } });
    expect(response.status).toBe(200);
    // The API does not see the name of the page.
    expect(seen[0]!.headers.has("x-mail-page-user")).toBe(false);
  });

  test.each(
    CHANGES.flatMap(([method, path]) => [
      [method, path, "another user", "u-2"] as const,
      [method, path, "an empty name", ""] as const,
      [method, path, "no name", null] as const,
    ])
  )("%s %s with %s stops here", async (method, path, _name, user) => {
    const headers = new Headers({ "sec-fetch-site": "same-origin" });
    headers.set("cookie", await sessionCookie());
    if (user !== null) headers.set("x-mail-page-user", user);
    const request = new NextRequest(`${ORIGIN}/api/oba${path}`, { method, headers });
    const response = await route[method](request);
    expect(response.status).toBe(409);
    expect(await response.json()).toMatchObject({ error: { code: "USER_CHANGED" } });
    expect(seen).toEqual([]);
  });

  test("a session that does not say whose it is changes nothing", async () => {
    const cookie = await sessionCookie({ id_token: undefined });
    expect((await call("/mail/messages", { method: "POST", cookie })).status).toBe(409);
    expect(seen).toEqual([]);
  });

  test("a read needs no name, but a wrong one is refused", async () => {
    const read = (user: string) => call("/mail/counts", { headers: { "x-mail-page-user": user } });
    expect((await read("")).status).toBe(200);
    expect((await read("u-2")).status).toBe(409);
    expect(seen).toHaveLength(1);
  });
});

describe("where a request may go", () => {
  test("keeps the API's base path, the encoded path and the query", async () => {
    await call("/mail/messages/a%20b=/attachments/1?folder=inbox&q=a%2Fb");
    expect(seen.map(({ path }) => path)).toEqual([
      "/v1/mail/messages/a%20b=/attachments/1?folder=inbox&q=a%2Fb",
    ]);
  });

  test.each([
    "/actuator/health",
    "/swagger-ui/index.html",
    "/kazan/integrations/github/webhook",
    "/mailbox",
    "//evil.example/mail",
    "/http://evil.example/mail",
    "/@evil.example/mail",
    "/mail/../actuator/health",
    "/mail/%2e%2e/actuator/health",
    "/mail/%2e%2e%2factuator",
    "/mail/..%2factuator",
    "/mail/..%5cactuator",
    "/mail/%252e%252e/actuator",
    "/mail/..;/actuator",
    "/mail/%2e%2e%3b/actuator",
    "/mail//actuator",
    "/mail/%00",
    "/mail/a%0d%0ab",
    "/../auth/session",
    "/../../mail/messages",
  ])("refuses %s", async (path) => {
    expect((await call(path)).status).toBe(404);
    expect(seen).toEqual([]);
  });

  test.each(["GET", "PUT"])("lets %s /users/me through", async (method) => {
    expect((await call("/users/me", { method })).status).toBe(200);
    expect(seen.map((request) => `${request.method} ${request.path}`)).toEqual([
      `${method} /v1/users/me`,
    ]);
  });

  test.each([
    ["DELETE", "/users/me"],
    ["POST", "/users/me"],
    ["PATCH", "/users/me"],
    ["GET", "/users"],
    ["GET", "/users/"],
    ["GET", "/users/me/"],
    ["GET", "/users/me/sessions"],
    ["PUT", "/users/11111111-1111-4111-8111-111111111111"],
    ["GET", "/users/%6de"],
    ["GET", "/USERS/ME"],
  ])("refuses %s %s, which Mail does not use", async (method, path) => {
    expect((await call(path, { method })).status).toBe(404);
    expect(seen).toEqual([]);
  });

  const NOTIFICATION = "11111111-1111-4111-8111-111111111111";

  test.each([
    ["GET", "/inbox/notifications?unreadOnly=false&page=0"],
    ["GET", "/inbox/notifications/unread-count"],
    ["PUT", "/inbox/notifications/read-all"],
    ["PUT", `/inbox/notifications/${NOTIFICATION}/read`],
  ])("lets the bell's %s %s through", async (method, path) => {
    expect((await call(path, { method })).status).toBe(200);
    expect(seen.map((request) => `${request.method} ${request.path}`)).toEqual([
      `${method} /v1${path}`,
    ]);
  });

  test.each([
    ["POST", "/inbox/notifications"],
    ["DELETE", "/inbox/notifications"],
    ["PUT", "/inbox/notifications/unread-count"],
    ["GET", "/inbox/notifications/read-all"],
    ["GET", `/inbox/notifications/${NOTIFICATION}/read`],
    ["DELETE", `/inbox/notifications/${NOTIFICATION}`],
    ["PUT", "/inbox/notifications/not-a-guid/read"],
    ["PUT", "/inbox/notifications/../../users/me/read"],
    ["PUT", `/inbox/notifications/${NOTIFICATION}%2f..%2f/read`],
    ["PUT", `/inbox/notifications/${NOTIFICATION}/read/`],
    ["PUT", `/inbox/notifications/${NOTIFICATION}/read/more`],
    ["GET", "/inbox/notifications/"],
    ["GET", "/inbox"],
  ])("refuses %s %s, which the bell does not send", async (method, path) => {
    expect((await call(path, { method })).status).toBe(404);
    expect(seen).toEqual([]);
  });

  test.each(["GET", "POST", "PUT", "PATCH", "DELETE"])(
    "lets %s through to the mail endpoints",
    async (method) => {
      expect((await call("/mail/messages/1", { method })).status).toBe(200);
    }
  );

  test("does not follow a redirect, which would take the token along", async () => {
    answer = () =>
      new Response(null, { status: 302, headers: { location: "https://evil.example/" } });
    const response = await call("/users/me");
    expect(response.status).toBe(502);
    expect(response.headers.has("location")).toBe(false);
    expect(seen).toHaveLength(1);
  });
});

describe("headers", () => {
  test("sends only the listed headers, with the session's own token", async () => {
    await call("/mail/messages", {
      method: "POST",
      body: "{}",
      headers: {
        authorization: "Bearer from-the-browser",
        "x-organization-id": "org-2",
        "content-type": "application/json",
        "if-none-match": '"1"',
        range: "bytes=0-1",
        "x-forwarded-for": "10.0.0.1",
        "x-custom": "1",
        origin: ORIGIN,
      },
    });
    const { headers, method, body } = seen[0]!;
    expect([method, body]).toEqual(["POST", "{}"]);
    expect(headers.get("authorization")).toBe(`Bearer ${VALID}`);
    expect(headers.get("x-organization-id")).toBe("org-2");
    expect(headers.get("content-type")).toBe("application/json");
    expect(headers.get("if-none-match")).toBe('"1"');
    expect(headers.get("range")).toBe("bytes=0-1");
    for (const name of ["cookie", "origin", "x-forwarded-for", "x-custom", "sec-fetch-site"]) {
      expect(headers.has(name)).toBe(false);
    }
  });

  test("a request without an organization is sent without one", async () => {
    await call("/users/me");
    expect(seen[0]!.headers.has("x-organization-id")).toBe(false);
  });

  test("hands only the listed response headers on, and stops an answer from running as a page", async () => {
    answer = () =>
      new Response("<script>alert(1)</script>", {
        headers: {
          "content-type": "text/html",
          "content-disposition": 'attachment; filename="a.html"',
          "set-cookie": "JSESSIONID=1",
          "access-control-allow-origin": "*",
          server: "secret-version",
        },
      });
    const { headers } = await call("/mail/messages/1/attachments/1");
    expect(headers.get("content-disposition")).toBe('attachment; filename="a.html"');
    for (const name of ["set-cookie", "access-control-allow-origin", "server"]) {
      expect(headers.has(name)).toBe(false);
    }
    expect(headers.get("x-content-type-options")).toBe("nosniff");
    expect(headers.get("content-security-policy")).toContain("sandbox");
    expect(headers.get("cache-control")).toBe("private, no-store");
  });
});

describe("answers", () => {
  test.each([400, 401, 403, 404, 409, 413, 422, 429, 500, 503])(
    "hands a %d on with its body",
    async (status) => {
      const body = {
        success: false,
        message: "no",
        error: { code: "X", message: "no", errorValues: { a: 1 } },
      };
      answer = () => Response.json(body, { status, headers: { "retry-after": "7" } });
      const response = await call("/mail/messages");
      expect(response.status).toBe(status);
      expect(response.headers.get("retry-after")).toBe("7");
      expect(await response.json()).toEqual(body);
    }
  );

  test.each([204, 304])("hands a %d on without a body", async (status) => {
    answer = () => new Response(null, { status });
    const response = await call("/mail/messages/1", { method: "DELETE" });
    expect([response.status, response.body]).toEqual([status, null]);
  });

  test("an API that cannot be reached gives a 502, and the log holds no query", async () => {
    const base = process.env.API_BASE_URL;
    process.env.API_BASE_URL = "http://localhost:1";
    try {
      const response = await call("/mail/messages?q=private-search");
      expect(response.status).toBe(502);
      expect(await response.json()).toMatchObject({ error: { code: "API_UNAVAILABLE" } });
      expect(JSON.stringify(logs.map((log) => log.mock.calls))).not.toContain("private-search");
    } finally {
      process.env.API_BASE_URL = base;
    }
  });

  test("a download reaches the browser before the API has sent all of it", async () => {
    let finish = () => {};
    answer = () =>
      new Response(
        new ReadableStream({
          start(controller) {
            controller.enqueue(new TextEncoder().encode("first"));
            finish = () => {
              controller.enqueue(new TextEncoder().encode("last"));
              controller.close();
            };
          },
        })
      );
    const reader = (await call("/mail/messages/1/attachments/1")).body!.getReader();
    expect(new TextDecoder().decode((await reader.read()).value)).toBe("first");
    finish();
    expect(new TextDecoder().decode((await reader.read()).value)).toBe("last");
  });

  test("an upload reaches the API before the browser has sent all of it", async () => {
    let finish = () => {};
    let firstAtApi = "";
    answer = async (request) => {
      const reader = request.body!.getReader();
      firstAtApi = new TextDecoder().decode((await reader.read()).value);
      finish();
      let rest = "";
      for (let part = await reader.read(); !part.done; part = await reader.read()) {
        rest += new TextDecoder().decode(part.value);
      }
      return Response.json({ rest });
    };
    const body = new ReadableStream({
      start(controller) {
        controller.enqueue(new TextEncoder().encode("first"));
        finish = () => {
          controller.enqueue(new TextEncoder().encode("last"));
          controller.close();
        };
      },
    });
    const response = await call("/mail/stream-up", { method: "POST", body });
    expect(firstAtApi).toBe("first");
    expect(await response.json()).toEqual({ rest: "last" });
  });
});

describe("the access token", () => {
  test("a valid session leaves its cookie alone", async () => {
    const response = await call("/users/me");
    expect(response.headers.getSetCookie()).toEqual([]);
    expect(grants).toBe(0);
  });

  test("two requests with an expired token share one renewal and store the new session", async () => {
    const cookie = await sessionCookie({ expiresAt: now() - 10 });
    const responses = await Promise.all([
      call("/users/me", { cookie }),
      call("/mail/counts", { cookie }),
    ]);

    expect(responses.map(({ status }) => status)).toEqual([200, 200]);
    expect(grants).toBe(1);
    expect(seen.map(({ headers }) => headers.get("authorization"))).toEqual([
      `Bearer ${RENEWED}`,
      `Bearer ${RENEWED}`,
    ]);
    const stored = responses[0]!.headers
      .getSetCookie()
      .find((value) => value.startsWith(`${COOKIE}=`))!;
    expect(stored).toContain("HttpOnly");
    // The stored cookie holds the new token: the next call needs no renewal.
    await call("/users/me", { cookie: stored.split(";")[0]! });
    expect(grants).toBe(1);
  });

  test("a request of another page user still stores the renewed session", async () => {
    const response = await call("/mail/messages", {
      method: "POST",
      cookie: await sessionCookie({ expiresAt: now() - 10 }),
      headers: { "x-mail-page-user": "u-2" },
    });
    expect(response.status).toBe(409);
    expect(grants).toBe(1);
    expect(response.headers.getSetCookie().some((value) => value.startsWith(`${COOKIE}=`))).toBe(
      true
    );
    expect(seen).toEqual([]);
  });

  test("a refused renewal gives 401 and leaves the cookie to the session read", async () => {
    grantStatus = 400;
    const response = await call("/users/me", {
      cookie: await sessionCookie({ expiresAt: now() - 10 }),
    });
    expect(response.status).toBe(401);
    expect(response.headers.getSetCookie()).toEqual([]);
    expect(seen).toEqual([]);
  });

  test("no response to the browser holds a token, and no log does", async () => {
    const expired = await sessionCookie({ expiresAt: now() - 10 });
    const authRequest = (method: string, cookie: string, body?: unknown) =>
      new NextRequest(`${ORIGIN}/api/auth/session`, {
        method,
        headers: { cookie, "content-type": "application/json" },
        body: body ? JSON.stringify(body) : undefined,
      });
    const session = await authRoute.GET(authRequest("GET", await sessionCookie()));
    expect(await session.clone().json()).toMatchObject({
      tokenOnServer: true,
      user: { email: "a@korur.com", defaultOrganizationId: "org-1" },
    });

    const texts = await Promise.all(
      [
        session,
        await authRoute.GET(authRequest("GET", expired)),
        await call("/users/me"),
        await call("/users/me", { cookie: expired }),
        await call("/nowhere"),
        await call("/users/me", { cookie: null }),
      ].map(visible)
    );
    const logged = JSON.stringify(logs.map((log) => log.mock.calls));
    for (const text of [...texts, logged]) {
      for (const secret of [
        VALID,
        RENEWED,
        "refresh-1",
        "refresh-2",
        "client-secret",
        "accessToken",
      ]) {
        expect(text).not.toContain(secret);
      }
    }
  });
});
