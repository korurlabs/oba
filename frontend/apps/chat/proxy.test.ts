import { describe, expect, test } from "bun:test";
import { config } from "./proxy";

// The matcher holds no path parameters, so it is the regular expression Next
// compiles it to. Next's own matcher helper is not used: loading it patches
// `console.error` for every later test file in the process.
const matcher = new RegExp(`^${config.matcher}$`);
const runsOn = (path: string) => matcher.test(path);

describe("chat proxy matcher", () => {
  test("runs on page paths", () => {
    expect(runsOn("/")).toBe(true);
    expect(runsOn("/en")).toBe(true);
    expect(runsOn("/chats")).toBe(true);
    expect(runsOn("/chats/general")).toBe(true);
  });

  test("skips the API, Next assets and files", () => {
    expect(runsOn("/api/auth/login")).toBe(false);
    expect(runsOn("/_next/static/chunks/main.js")).toBe(false);
    expect(runsOn("/icon.svg")).toBe(false);
  });
});
