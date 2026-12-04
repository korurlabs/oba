import { describe, expect, test } from "bun:test";
import {
  readSidebarPreferences,
  withSidebarPreferences,
  type SidebarPreferences,
} from "./use-sidebar-board-preferences";

const record = (pinnedBoardIds: string[]): SidebarPreferences => ({
  boardOrder: [],
  pinnedBoardIds,
  childBoardOrder: {},
  pinnedChildBoardIds: {},
  pinnedDisplayOrder: pinnedBoardIds,
});

describe("readSidebarPreferences", () => {
  test("reads the organization's own record", () => {
    const preferences = {
      sidebar: record(["shared"]),
      kazanSidebar: { "org-a": record(["a"]), "org-b": record(["b"]) },
    };
    expect(readSidebarPreferences(preferences, "org-b")?.pinnedBoardIds).toEqual(["b"]);
  });

  test("falls back to the record older versions shared by every organization", () => {
    const preferences = { sidebar: record(["shared"]), kazanSidebar: { "org-a": record(["a"]) } };
    expect(readSidebarPreferences(preferences, "org-b")?.pinnedBoardIds).toEqual(["shared"]);
  });

  test("is null when nothing is saved", () => {
    expect(readSidebarPreferences({ theme: "dark" }, "org-a")).toBeNull();
    expect(readSidebarPreferences(undefined, "org-a")).toBeNull();
  });
});

describe("withSidebarPreferences", () => {
  test("replaces only the organization's record", () => {
    const preferences = {
      theme: "dark",
      sidebar: record(["shared"]),
      kazanSidebar: { "org-a": record(["a"]) },
    };
    const next = withSidebarPreferences(preferences, "org-b", record(["b"]));
    expect(next).toEqual({
      theme: "dark",
      sidebar: record(["shared"]),
      kazanSidebar: { "org-a": record(["a"]), "org-b": record(["b"]) },
    });
  });
});
