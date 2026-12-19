import { describe, expect, test } from "bun:test";
import type { PageListItem } from "../schemas";
import { canDragPage, canDropUnder, resolvePageDrop, subtreeHeight, zoneAt } from "./page-drop";

function page(id: string, parentPath: string | null, position: number): PageListItem {
  const parentId = parentPath === null ? null : parentPath.split("/").pop()!;
  return {
    id,
    parentId,
    rootId: parentPath === null ? null : parentPath.split("/")[0]!,
    slug: id,
    path: parentPath === null ? id : `${parentPath}/${id}`,
    position,
    compliance: false,
    titles: {},
    level: "EDIT",
  };
}

// tech (space)          isms (space)
// ├── a                 └── x
// │   └── a1
// ├── b
// └── c
const TREE: PageListItem[] = [
  page("tech", null, 0),
  page("isms", null, 1),
  page("a", "tech", 0),
  page("a1", "tech/a", 0),
  page("b", "tech", 1024),
  page("c", "tech", 2048),
  page("x", "isms", 0),
];

describe("drop zone", () => {
  const row = { top: 100, height: 40, hasVisibleChildren: false };

  test("places a drop beside the row near its edges and inside it in the middle", () => {
    expect(zoneAt(row, 105)).toBe("before");
    expect(zoneAt(row, 120)).toBe("inside");
    expect(zoneAt(row, 135)).toBe("after");
  });

  test("treats the bottom edge of an open row with children as inside", () => {
    expect(zoneAt({ ...row, hasVisibleChildren: true }, 135)).toBe("inside");
  });
});

describe("page drop", () => {
  test("puts a page dropped inside another as that page's last child", () => {
    expect(resolvePageDrop(TREE, "c", "a", "inside")).toEqual({ parentId: "a", index: 1 });
    expect(resolvePageDrop(TREE, "x", "b", "inside")).toEqual({ parentId: "b", index: 0 });
  });

  test("moves a space inside another space", () => {
    expect(resolvePageDrop(TREE, "isms", "tech", "inside")).toEqual({
      parentId: "tech",
      index: 3,
    });
  });

  test("places a page before or after a sibling", () => {
    expect(resolvePageDrop(TREE, "c", "a", "before")).toEqual({ parentId: "tech", index: 0 });
    expect(resolvePageDrop(TREE, "a", "c", "after")).toEqual({ parentId: "tech", index: 2 });
    expect(resolvePageDrop(TREE, "x", "a1", "after")).toEqual({ parentId: "a", index: 1 });
  });

  test("refuses a drop into the page's own subtree", () => {
    expect(resolvePageDrop(TREE, "a", "a", "inside")).toBeNull();
    expect(resolvePageDrop(TREE, "a", "a1", "inside")).toBeNull();
    expect(resolvePageDrop(TREE, "tech", "b", "inside")).toBeNull();
  });

  test("refuses a drop beside a space, as a page cannot become a space", () => {
    expect(resolvePageDrop(TREE, "a", "isms", "before")).toBeNull();
    expect(resolvePageDrop(TREE, "isms", "tech", "after")).toBeNull();
  });

  test("refuses a drop that changes nothing", () => {
    expect(resolvePageDrop(TREE, "b", "a", "after")).toBeNull();
    expect(resolvePageDrop(TREE, "b", "c", "before")).toBeNull();
    expect(resolvePageDrop(TREE, "c", "tech", "inside")).toBeNull();
    expect(resolvePageDrop(TREE, "a1", "a", "inside")).toBeNull();
  });

  test("refuses a drop that takes the deepest page past the depth limit", () => {
    const chain: PageListItem[] = [page("d1", null, 0)];
    for (let level = 2; level <= 10; level++) {
      chain.push(page(`d${level}`, chain[chain.length - 1]!.path, 0));
    }
    const deep = [...chain, page("s", null, 1), page("s1", "s", 0)];
    expect(subtreeHeight(deep, "s")).toBe(2);
    expect(resolvePageDrop(deep, "s1", "d9", "inside")).toEqual({ parentId: "d9", index: 1 });
    expect(resolvePageDrop(deep, "s1", "d10", "inside")).toBeNull();
    expect(resolvePageDrop(deep, "s", "d9", "inside")).toBeNull();
    expect(resolvePageDrop(deep, "s", "d8", "inside")).toEqual({ parentId: "d8", index: 1 });
  });

  test("answers null for a page the tree does not hold", () => {
    expect(resolvePageDrop(TREE, "missing", "a", "inside")).toBeNull();
  });
});

describe("move rights", () => {
  const member = { isMember: true, isAdmin: false };
  const admin = { isMember: true, isAdmin: true };
  const guest = { isMember: false, isAdmin: false };
  const tree = TREE.map((item) =>
    item.id === "tech" ? { ...item, level: "MANAGE" as const } : item
  );
  const byId = (id: string) => tree.find((item) => item.id === id)!;

  test("lets a member with EDIT on the space drag its pages, never a guest", () => {
    expect(canDragPage(tree, byId("a1"), member)).toBe(true);
    expect(canDragPage(tree, byId("x"), member)).toBe(true);
    expect(canDragPage(tree, byId("a1"), guest)).toBe(false);
    expect(
      canDragPage(
        [...tree.filter((item) => item.id !== "isms"), { ...byId("isms"), level: "VIEW" }],
        byId("x"),
        member
      )
    ).toBe(false);
  });

  test("lets only an organization admin who manages a space drag it", () => {
    expect(canDragPage(tree, byId("tech"), admin)).toBe(true);
    expect(canDragPage(tree, byId("tech"), member)).toBe(false);
    expect(canDragPage(tree, byId("isms"), admin)).toBe(false);
  });

  test("puts a page under a page of a space the reader may edit", () => {
    expect(canDropUnder(tree, byId("x"), byId("a"), member)).toBe(true);
    expect(canDropUnder(tree, byId("x"), byId("a"), guest)).toBe(false);
  });

  test("puts a space only under a page of a space the reader manages", () => {
    expect(canDropUnder(tree, byId("isms"), byId("a"), admin)).toBe(true);
    expect(canDropUnder(tree, byId("tech"), byId("x"), admin)).toBe(false);
  });
});
