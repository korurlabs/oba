import { describe, expect, test } from "bun:test";
import { config } from "./proxy";

// The matcher holds no path parameters, so it is the regular expression Next
// compiles it to. Next's own matcher helper is not used: loading it patches
// `console.error` for every later test file in the process.
const matcher = new RegExp(`^${config.matcher}$`);
const runsOn = (path: string) => matcher.test(path);

describe("drive proxy matcher", () => {
  test("runs on page paths", () => {
    expect(runsOn("/")).toBe(true);
    expect(runsOn("/documents")).toBe(true);
    expect(runsOn("/documents/d-1/edit")).toBe(true);
    expect(runsOn("/officers")).toBe(true);
    expect(runsOn("/office-supplies/list")).toBe(true);
  });

  test("leaves the office editor's paths to the editor", () => {
    expect(runsOn("/office")).toBe(false);
    expect(runsOn("/office/web-apps/apps/api/documents/api.js")).toBe(false);
    expect(runsOn("/office/healthcheck")).toBe(false);
    expect(runsOn("/office/9.3.9-abc/doc/blob-1/c/")).toBe(false);
  });

  test("skips the API, Next assets and files", () => {
    expect(runsOn("/api/auth/login")).toBe(false);
    expect(runsOn("/_next/static/chunks/main.js")).toBe(false);
    expect(runsOn("/favicon.ico")).toBe(false);
  });
});
