import { describe, expect, test } from "bun:test";
import { SECTION_GROUPS, SECTION_SLUGS, isSectionSlug } from "./sections";

describe("sections", () => {
  test("lists the approved sections in sidebar order", () => {
    expect(SECTION_SLUGS).toEqual([
      "isms",
      "suppliers",
      "assets",
      "risks",
      "access",
      "expirations",
      "controls",
      "policies",
      "evidence",
      "audits",
      "management-reviews",
      "protection",
      "infrastructure",
      "monitoring",
      "guides",
      "recommendations",
      "laws",
      "incentives",
    ]);
    expect(SECTION_GROUPS.map((group) => group.key)).toEqual(["isms", "technology", "legal"]);
  });

  test("accepts only a section slug as a route segment", () => {
    expect(isSectionSlug("policies")).toBe(true);
    expect(isSectionSlug("Policies")).toBe(false);
    expect(isSectionSlug("policy")).toBe(false);
    expect(isSectionSlug("pages")).toBe(false);
    expect(isSectionSlug("")).toBe(false);
  });
});
