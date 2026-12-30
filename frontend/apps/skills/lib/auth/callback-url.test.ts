import { describe, expect, test } from "bun:test";

import { safeCallbackPath } from "./callback-url";

const ORIGIN = "https://skills.korur.com";

describe("safeCallbackPath", () => {
  test.each([
    "/",
    "/users",
    "/users?page=2&sort=name",
    "/rules#security",
    "/rules?tab=agents&q=a%20b#top",
    "/sessions?q=two words",
    "/sessions?from=https://example.com/a",
    "/sessions?q=a%09b%0Ac",
  ])("keeps the path %p as it is", (path) => {
    expect(safeCallbackPath(path)).toBe(path);
  });

  test.each([
    "/%2Fexample.com",
    "/%2F%2Fexample.com",
    "/%5Cexample.com",
    "/%09/example.com",
    "/%0A/example.com",
    "/%0D/example.com",
    "/.//example.com",
  ])("keeps %p, which stays on this site", (path) => {
    expect(safeCallbackPath(path)).toBe(path);
    expect(new URL(path, ORIGIN).origin).toBe(ORIGIN);
  });

  test.each([
    "//example.com",
    "///example.com",
    "/\\example.com",
    "/\t/example.com",
    "/\n/example.com",
    "/\r/example.com",
    "/\r\n/example.com",
    "/\t\\example.com",
    "\t//example.com",
    "\\\\example.com",
  ])("does not take %p for a path", (value) => {
    expect(safeCallbackPath(value)).toBeNull();
  });

  test.each([
    null,
    "",
    "users",
    "https://example.com/",
    "https://kazan.korur.com/home",
    `${ORIGIN}/users`,
  ])("accepts paths only, not %p", (value) => {
    expect(safeCallbackPath(value)).toBeNull();
  });
});
