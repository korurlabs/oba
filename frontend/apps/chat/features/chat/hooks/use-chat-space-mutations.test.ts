import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ChatSpaceResponse } from "../schemas";

// The API module is replaced so that the calls of a save are recorded in order.
let calls: unknown[][];
const actualApi = { ...(await import("../api")) };
const record =
  (name: string) =>
  async (...args: unknown[]) => {
    calls.push([name, ...args]);
    return { data: null };
  };
mock.module("../api", () => ({
  ...actualApi,
  renameChatSpace: record("rename"),
  addChatSpaceMembers: record("addMembers"),
  addChatSpaceOrganizationGroups: record("addGroups"),
  removeChatSpaceOrganizationGroup: record("removeGroup"),
}));
afterAll(() => {
  mock.module("../api", () => actualApi);
});

const { saveChatSpace } = await import("./use-chat-space-mutations");

const space: ChatSpaceResponse = {
  id: "s-1",
  name: "Korur",
  position: 0,
  member: true,
  memberCount: 4,
  groups: [],
  organizationGroups: [
    { id: "og-1", name: "Everyone", type: "EVERYONE" },
    { id: "og-2", name: "Owners", type: "CUSTOM" },
  ],
  memberIds: ["u-1"],
  createdAt: "2026-12-01T00:00:00Z",
};

beforeEach(() => {
  calls = [];
});

describe("saveChatSpace", () => {
  const openedGroupIds = ["og-1", "og-2"];

  test("sends nothing when nothing changed", async () => {
    await saveChatSpace({
      space,
      values: { name: " Korur ", memberIds: [], groupIds: ["og-2", "og-1"] },
      openedGroupIds,
    });

    expect(calls).toEqual([]);
  });

  test("renames, adds people, assigns new groups in one call and unassigns removed ones one by one", async () => {
    await saveChatSpace({
      space,
      values: { name: " Korurtay ", memberIds: ["u-1"], groupIds: ["og-1", "og-3", "og-4"] },
      openedGroupIds,
    });

    expect(calls).toEqual([
      ["rename", "s-1", { name: "Korurtay" }],
      ["addMembers", "s-1", { userIds: ["u-1"] }],
      ["addGroups", "s-1", { groupIds: ["og-3", "og-4"] }],
      ["removeGroup", "s-1", "og-2"],
    ]);
  });

  test("leaves alone what someone else assigned or unassigned while the dialog was open", async () => {
    await saveChatSpace({
      space,
      values: { name: "Korur", memberIds: [], groupIds: ["og-1", "og-5"] },
      openedGroupIds: ["og-1", "og-5"],
    });

    expect(calls).toEqual([]);
  });
});
