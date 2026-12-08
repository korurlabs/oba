import { describe, expect, test } from "bun:test";
import { COMPLIANCE_ROUTES, controlKeyHref, vulnerabilityKeyHref } from "./compliance-routes";

describe("controlKeyHref", () => {
  test("opens the control list on the exact key, not a partial search", () => {
    expect(controlKeyHref("KCTL-1")).toBe("/compliance/controls?key=KCTL-1");
    expect(controlKeyHref("KCTL-1")).not.toContain("search=");
  });

  test("encodes a key that is not URL-safe", () => {
    expect(controlKeyHref("A&B 1")).toBe(`${COMPLIANCE_ROUTES.controls}?key=A%26B%201`);
  });
});

describe("vulnerabilityKeyHref", () => {
  test("opens the vulnerability list on the exact key, not a partial search", () => {
    expect(vulnerabilityKeyHref("KVE-1")).toBe("/vulnerabilities?key=KVE-1");
    expect(vulnerabilityKeyHref("KVE-1")).not.toContain("search=");
    expect(vulnerabilityKeyHref("A&B 1")).toBe("/vulnerabilities?key=A%26B%201");
  });
});

describe("COMPLIANCE_ROUTES", () => {
  test("keeps the score page on /compliance", () => {
    expect(COMPLIANCE_ROUTES.score).toBe("/compliance");
  });
});
