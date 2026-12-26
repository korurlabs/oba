import { afterEach, describe, expect, test } from "bun:test";

import { isSafeCallbackUrl, resolveCallbackUrl, sanitizeCallbackUrl } from "./callback-url";

const originalNodeEnv = process.env.NODE_ENV;

afterEach(() => {
  process.env.NODE_ENV = originalNodeEnv;
});

describe("sanitizeCallbackUrl", () => {
  test.each([undefined, null, ""])("returns undefined for %p", (raw) => {
    expect(sanitizeCallbackUrl(raw)).toBeUndefined();
  });

  test.each(["/", "/invitations", "/organizations/org-1?tab=members"])(
    "keeps the same-origin path %s",
    (path) => {
      expect(sanitizeCallbackUrl(path)).toBe(path);
    },
  );

  test.each(["//evil.example", "/\\evil.example", "/\t/evil.example", "/\n/evil.example"])(
    "refuses the path %p that a browser resolves to another origin",
    (path) => {
      expect(sanitizeCallbackUrl(path)).toBeUndefined();
    },
  );

  test.each([
    "https://kazan.korur.com/home",
    "https://ulak.korur.com/",
    "https://korur.com",
    "https://app.sensey.io/x",
    "http://localhost:3002/home",
  ])("keeps the trusted absolute URL %s", (url) => {
    expect(sanitizeCallbackUrl(url)).toBe(url);
  });

  test.each([
    "https://evil.example/",
    "https://korur.com.evil.example/",
    "https://evilkorur.com/",
    "https://ulak.korur.com@evil.example/",
    "javascript://localhost/%0aalert(1)",
    "ftp://localhost/file",
    "http://korur.com/",
    "http://kazan.korur.com/home",
    "http://sensey.io/",
    "http://app.sensey.io/x",
    "not a url",
  ])("refuses the absolute value %s", (url) => {
    expect(sanitizeCallbackUrl(url)).toBeUndefined();
  });
});

describe("isSafeCallbackUrl", () => {
  test("trusts an http *.localhost instance host only in development", () => {
    const url = "http://oba-kazan-epics.localhost:26101/home";

    process.env.NODE_ENV = "production";
    expect(isSafeCallbackUrl(url)).toBe(false);

    process.env.NODE_ENV = "development";
    expect(isSafeCallbackUrl(url)).toBe(true);
  });

  test("never trusts an https *.localhost host", () => {
    process.env.NODE_ENV = "development";

    expect(isSafeCallbackUrl("https://oba.localhost/home")).toBe(false);
  });
});

describe("resolveCallbackUrl", () => {
  const BASE = "https://drive.korur.com";

  test.each(["/", "/files?folder=1#top", "/%2Fexample.com"])("puts the path %s on the base address", (path) => {
    expect(resolveCallbackUrl(path, BASE)).toBe(`${BASE}${path}`);
  });

  test.each([
    `${BASE}/files`,
    "https://mail.korur.com/later",
    "https://app.sensey.io/x",
    "http://localhost:3002/home",
    "https://ada@mail.korur.com/later",
  ])("keeps %s", (url) => {
    expect(resolveCallbackUrl(url, BASE)).toBe(url);
  });

  test("keeps the app's own origin on any host", () => {
    expect(resolveCallbackUrl("https://oba.example.org/x", "https://oba.example.org")).toBe("https://oba.example.org/x");
    expect(resolveCallbackUrl("http://oba.example.org/x", "http://oba.example.org")).toBe("http://oba.example.org/x");
    expect(resolveCallbackUrl("http://oba.example.org/x", "https://oba.example.org")).toBe("https://oba.example.org");
    expect(resolveCallbackUrl("https://oba.example.org:8443/x", "https://oba.example.org")).toBe("https://oba.example.org");
  });

  test("keeps an http *.localhost instance host only in development", () => {
    const url = "http://oba-kazan.localhost:26101/home";

    process.env.NODE_ENV = "production";
    expect(resolveCallbackUrl(url, BASE)).toBe(BASE);
    process.env.NODE_ENV = "development";
    expect(resolveCallbackUrl(url, BASE)).toBe(url);
  });

  test.each([
    "",
    "files",
    "//example.com",
    "/\\example.com",
    "/\t/example.com",
    "https://example.com/",
    "http://drive.korur.com/files",
    "http://mail.korur.com/later",
    "https://korur.com@example.com/",
    "https://drive.korur.com:443@example.com/",
    "http://localhost:1@example.com/",
    "http://localhost:@example.com/",
    "http://localhost.example.com/",
    "javascript://localhost/%0aalert(1)",
  ])("answers %p with the base address", (url) => {
    expect(resolveCallbackUrl(url, BASE)).toBe(BASE);
  });
});
