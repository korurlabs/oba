import { describe, expect, test } from "bun:test";
import { config } from "./proxy";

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

  test("skips the API, Next assets and files", () => {
    expect(runsOn("/api/auth/login")).toBe(false);
    expect(runsOn("/_next/static/chunks/main.js")).toBe(false);
    expect(runsOn("/icon.svg")).toBe(false);
  });
});
