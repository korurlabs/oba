import { afterEach, beforeEach, describe, expect, test } from "bun:test";
import { appSession } from "./app-session";
import {
  authCookieOverrides,
  ownSessionCookieDomain,
  sessionCookieDomain,
  sessionCookieName,
} from "./session-cookie";

const MAIL_URL = "https://mail.korur.com";
const SHARED_URLS = ["https://kazan.korur.com", "https://kazan-dev.korur.com", "http://localhost:3002", undefined];

let previous: string | undefined;

beforeEach(() => {
  previous = process.env.OBA_AUTH_SESSION;
  delete process.env.OBA_AUTH_SESSION;
});

afterEach(() => {
  if (previous === undefined) delete process.env.OBA_AUTH_SESSION;
  else process.env.OBA_AUTH_SESSION = previous;
});

function asMail<T>(run: () => T): T {
  process.env.OBA_AUTH_SESSION = "mail";
  try {
    return run();
  } finally {
    delete process.env.OBA_AUTH_SESSION;
  }
}

describe("the shared session", () => {
  test("asks for the identity scopes only, so its token opens no mailbox", () => {
    expect(appSession()).toEqual({ scope: "openid profile email" });
  });

  test("keeps its cookie names and domain", () => {
    expect(SHARED_URLS.map((url) => sessionCookieName(url))).toEqual([
      "__Secure-authjs.session-token",
      "__Secure-authjs-dev.session-token",
      "oba.session-token",
      "authjs.session-token",
    ]);
    expect(ownSessionCookieDomain("https://kazan.korur.com")).toBe(".korur.com");
    expect(authCookieOverrides(undefined)).toBeUndefined();
  });
});

describe("the session of Mail", () => {
  test("asks for the mail scopes on top of the identity scopes", () => {
    expect(asMail(() => appSession().scope.split(" "))).toEqual([
      "openid",
      "profile",
      "email",
      "urn:ietf:params:oauth:scope:mail",
      "urn:ietf:params:oauth:scope:contacts",
      "urn:ietf:params:oauth:scope:calendars",
    ]);
  });

  test("is written for Mail's host only, under a name that forbids a domain", () => {
    expect(asMail(() => authCookieOverrides(MAIL_URL))).toEqual({
      sessionToken: {
        name: "__Host-oba-mail.session-token",
        options: { httpOnly: true, sameSite: "lax", path: "/", secure: true, domain: undefined },
      },
    });
  });

  test("has a name of its own over plain http and without AUTH_URL", () => {
    asMail(() => {
      expect(authCookieOverrides("http://localhost:3022")?.sessionToken?.name).toBe("oba-mail.session-token");
      expect(authCookieOverrides(undefined)?.sessionToken?.name).toBe("oba-mail.session-token");
    });
  });

  // Auth.js joins every cookie whose name starts with the session name.
  test("no app reads the cookie of the other session as its own", () => {
    const shared = SHARED_URLS.map((url) => sessionCookieName(url));
    const mail = asMail(() => [MAIL_URL, "http://localhost:3022", undefined].map((url) => sessionCookieName(url)));
    for (const sharedName of shared) {
      for (const mailName of mail) {
        expect(mailName.startsWith(sharedName)).toBe(false);
        expect(sharedName.startsWith(mailName)).toBe(false);
      }
    }
  });

  test("leaves the domain of the shared language cookie alone", () => {
    expect(asMail(() => sessionCookieDomain(MAIL_URL))).toBe(".korur.com");
  });
});

test("an unknown session name throws instead of using the shared session", () => {
  process.env.OBA_AUTH_SESSION = "mial";
  expect(() => appSession()).toThrow("unknown session: mial");
});
