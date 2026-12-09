import { describe, expect, test } from "bun:test";
import {
  COMPLIANCE_ROUTES,
  assetHref,
  controlHref,
  evidenceHref,
  policyHref,
  requirementHref,
  riskHref,
  vulnerabilityKeyHref,
} from "./compliance-routes";

describe("item hrefs", () => {
  test("open each item's page under its register", () => {
    expect(assetHref("KAST-03")).toBe("/compliance/assets/KAST-03");
    expect(riskHref("KRSK-07")).toBe("/compliance/risks/KRSK-07");
    expect(controlHref("KCTL-1")).toBe("/compliance/controls/KCTL-1");
    expect(evidenceHref("KEVD-07")).toBe("/compliance/evidence/KEVD-07");
    expect(policyHref("KPOL-07")).toBe("/compliance/policies/KPOL-07");
    expect(requirementHref("A.8.13")).toBe("/compliance/requirements/A.8.13");
  });

  test("address a find without a key by its id", () => {
    const id = "0f8b1c2d-3e4f-4a5b-8c6d-7e8f9a0b1c2d";
    expect(assetHref(id)).toBe(`/compliance/assets/${id}`);
  });

  test("encode a reference that is not URL-safe", () => {
    expect(controlHref("A&B 1")).toBe(`${COMPLIANCE_ROUTES.controls}/A%26B%201`);
    expect(riskHref("x/y")).toBe(`${COMPLIANCE_ROUTES.risks}/x%2Fy`);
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
