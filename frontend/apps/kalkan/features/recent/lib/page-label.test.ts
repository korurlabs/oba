import { describe, expect, test } from "bun:test";
import type { PageListItem } from "@/features/pages/schemas";
import { listedPageTitle, spaceLabel } from "./page-label";

const ROOT: PageListItem = {
  id: "root",
  parentId: null,
  rootId: null,
  slug: "isms",
  path: "isms",
  position: 0,
  compliance: false,
  titles: { EN: "ISMS", TR: "BGYS" },
  level: "VIEW",
};

describe("spaceLabel", () => {
  test("names a space by its root's title, matching the slug in any case", () => {
    expect(spaceLabel([ROOT], "ISMS", "en")).toBe("ISMS");
    expect(spaceLabel([ROOT], "isms", "tr")).toBe("BGYS");
  });

  test("falls back to the slug for a root the tree does not hold", () => {
    expect(spaceLabel([ROOT], "drafts", "en")).toBe("drafts");
  });
});

describe("listedPageTitle", () => {
  test("uses the title when the page has one", () => {
    expect(listedPageTitle({ title: "Access policy", path: "policies/access" })).toBe(
      "Access policy"
    );
  });

  test("falls back to the last slug of the path", () => {
    expect(listedPageTitle({ title: null, path: "policies/access" })).toBe("access");
    expect(listedPageTitle({ title: "", path: "controls" })).toBe("controls");
  });
});
