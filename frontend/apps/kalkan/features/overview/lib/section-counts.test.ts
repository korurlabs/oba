import { describe, expect, test } from "bun:test";
import type { PageListItem } from "@/features/pages/schemas";
import { sectionCounts } from "./section-counts";

function page(
  id: string,
  slug: string,
  parentId: string | null,
  rootId: string | null,
  position = 0
) {
  return {
    id,
    parentId,
    rootId,
    slug,
    path: slug,
    position,
    compliance: false,
    titles: {},
    level: parentId === null ? "VIEW" : null,
  } satisfies PageListItem;
}

describe("sectionCounts", () => {
  test("counts every page below each root, at any depth, without the root, in root order", () => {
    const pages = [
      page("r1", "isms", null, null, 1),
      page("a", "access", "r1", "r1"),
      page("b", "backup", "r1", "r1"),
      page("c", "keys", "a", "r1"),
      page("r2", "Company", null, null, 0),
    ];

    const counts = sectionCounts(pages);

    expect(counts.map((count) => [count.root.id, count.pageCount])).toEqual([
      ["r2", 0],
      ["r1", 3],
    ]);
  });

  test("lists nothing for a tree without roots", () => {
    expect(sectionCounts([])).toEqual([]);
  });
});
