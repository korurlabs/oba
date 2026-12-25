import { expect, test } from "bun:test";
import { contentSecurityPolicy, createNonce } from "./content-security-policy";

const directives = (policy: string) =>
  new Map(
    policy.split("; ").map((part) => [part.split(" ")[0]!, part.split(" ").slice(1).join(" ")])
  );

test("a page reaches no server but Mail's, and runs only scripts with its nonce", () => {
  const policy = directives(contentSecurityPolicy("abc", "https://login.example/realms/x"));
  expect(policy.get("default-src")).toBe("'none'");
  expect(policy.get("script-src")).toBe("'self' 'nonce-abc'");
  expect(policy.get("connect-src")).toBe("'self'");
  expect(policy.get("img-src")).toBe("'self' data: blob:");
  expect(policy.get("frame-ancestors")).toBe("'none'");
  expect(policy.get("form-action")).toBe("'self' https://login.example");
});

test("a missing or broken login server address leaves form posts to Mail only", () => {
  for (const server of [undefined, "", "not a url; script-src *"]) {
    expect(directives(contentSecurityPolicy("abc", server)).get("form-action")).toBe("'self'");
  }
});

test("every page gets a nonce of its own that fits into the header", () => {
  const [first, second] = [createNonce(), createNonce()];
  expect(first).not.toBe(second);
  expect(first).toMatch(/^[A-Za-z0-9+/]+=*$/);
});
