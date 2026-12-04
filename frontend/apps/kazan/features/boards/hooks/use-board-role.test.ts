import { describe, expect, test } from "bun:test";
import { boardRolesOfTree, isBoardEditRole, isBoardManageRole } from "./use-board-role";

describe("boardRolesOfTree", () => {
  test("holds the reader's role on every board and child board", () => {
    const roles = boardRolesOfTree([
      {
        id: "parent",
        currentUserRole: "OWNER",
        childBoards: [
          { id: "child-a", currentUserRole: "VIEWER" },
          { id: "child-b", currentUserRole: "MEMBER" },
        ],
      },
      { id: "other", currentUserRole: "ADMIN", childBoards: null },
    ]);
    expect(Object.fromEntries(roles)).toEqual({
      parent: "OWNER",
      "child-a": "VIEWER",
      "child-b": "MEMBER",
      other: "ADMIN",
    });
  });

  test("keeps a role the list left out as undefined, so the member list is read for it", () => {
    const roles = boardRolesOfTree([
      { id: "old-server" },
      { id: "no-member", currentUserRole: null },
    ]);
    expect(roles.has("old-server")).toBe(true);
    expect(roles.get("old-server")).toBeUndefined();
    expect(roles.get("no-member")).toBeNull();
  });
});

describe("board role checks", () => {
  test("manage is OWNER or ADMIN", () => {
    expect(
      ["OWNER", "ADMIN", "MEMBER", "VIEWER"].map((r) => isBoardManageRole(r as never))
    ).toEqual([true, true, false, false]);
    expect(isBoardManageRole(null)).toBe(false);
    expect(isBoardManageRole(undefined)).toBe(false);
  });

  test("edit is any role but VIEWER, as the server asks of a board tickets move to", () => {
    expect(["OWNER", "ADMIN", "MEMBER", "VIEWER"].map((r) => isBoardEditRole(r as never))).toEqual([
      true,
      true,
      true,
      false,
    ]);
    expect(isBoardEditRole(null)).toBe(false);
  });
});
