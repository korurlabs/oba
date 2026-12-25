import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import type { ChatSpaceResponse } from "../schemas";

// The API module is replaced so that the calls of a save are recorded in order.
let calls: unknown[][];
let renameError: Error | null;
let addGroupsError: Error | null;
let addMembersError: Error | null;
let listed: ChatSpaceResponse[];
const actualApi = { ...(await import("../api")) };
const record =
  (name: string) =>
  async (...args: unknown[]) => {
    calls.push([name, ...args]);
    return { data: null };
  };
mock.module("../api", () => ({
  ...actualApi,
  renameChatSpace: async (id: string, data: { name: string; version: number }) => {
    calls.push(["rename", id, data]);
    if (renameError) throw renameError;
    return { data: { ...space, name: data.name, version: data.version + 1 } };
  },
  listChatSpaces: async () => {
    calls.push(["list"]);
    return { data: listed };
  },
  addChatSpaceMembers: async (...args: unknown[]) => {
    calls.push(["addMembers", ...args]);
    if (addMembersError) throw addMembersError;
    return { data: null };
  },
  addChatSpaceOrganizationGroups: async (...args: unknown[]) => {
    calls.push(["addGroups", ...args]);
    if (addGroupsError) throw addGroupsError;
    return { data: null };
  },
  removeChatSpaceOrganizationGroup: record("removeGroup"),
}));
afterAll(() => {
  mock.module("../api", () => actualApi);
});

const { ChatNameChangedError, isChatLayoutOutdated, saveChatSpace } = await import("./use-chat-space-mutations");

const space: ChatSpaceResponse = {
  id: "s-1",
  version: 3,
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
  users: {},
  createdAt: "2026-12-01T00:00:00Z",
};

let seen: { name: string; version: number }[];
const onSeen = ({ name, version }: { name: string; version: number }) => {
  seen.push({ name, version });
};

let added: (readonly string[])[];
const onPeopleAdded = (userIds: readonly string[]) => {
  added.push(userIds);
};

let opened: (readonly string[])[];
const onOpenedGroups = (groupIds: readonly string[]) => {
  opened.push(groupIds);
};

beforeEach(() => {
  added = [];
  opened = [];
  addGroupsError = null;
  addMembersError = null;
  calls = [];
  renameError = null;
  listed = [];
  seen = [];
});

describe("saveChatSpace", () => {
  const openedGroupIds = ["og-1", "og-2"];

  test("sends nothing when nothing changed", async () => {
    await saveChatSpace({
      space,
      seen: space,
      onSeen,
      onPeopleAdded,
      values: { name: " Korur ", memberIds: [], groupIds: ["og-2", "og-1"] },
      openedGroupIds,
      onOpenedGroups,
    });

    expect(calls).toEqual([]);
  });

  test("renames, adds people, assigns new groups in one call and unassigns removed ones one by one", async () => {
    await saveChatSpace({
      space,
      seen: space,
      onSeen,
      onPeopleAdded,
      values: { name: " Korurtay ", memberIds: ["u-1"], groupIds: ["og-1", "og-3", "og-4"] },
      openedGroupIds,
      onOpenedGroups,
    });

    expect(calls).toEqual([
      ["rename", "s-1", { name: "Korurtay", version: 3 }],
      ["addMembers", "s-1", { userIds: ["u-1"] }],
      ["addGroups", "s-1", { groupIds: ["og-3", "og-4"] }],
      ["removeGroup", "s-1", "og-2"],
    ]);
    expect(opened).toEqual([
      ["og-1", "og-2", "og-3", "og-4"],
      ["og-1", "og-3", "og-4"],
    ]);
  });

  describe("on a space with 50 groups, the most the server takes", () => {
    const ids = Array.from({ length: 50 }, (_, index) => `og-${index + 1}`);
    const kept = ids.slice(1);
    const withGroups = (groupIds: readonly string[]): ChatSpaceResponse => ({
      ...space,
      organizationGroups: groupIds.map((id) => ({ id, name: id, type: "CUSTOM" })),
    });
    const save = (now: ChatSpaceResponse, wanted: string[], openedIds: readonly string[]) =>
      saveChatSpace({
        space: now,
        seen: space,
        onSeen,
        onPeopleAdded,
        values: { name: "Korur", memberIds: [], groupIds: wanted },
        openedGroupIds: openedIds,
        onOpenedGroups,
      });

    test("replacing a group unassigns the old one before it assigns the new one", async () => {
      await save(withGroups(ids), [...kept, "og-new"], ids);

      expect(calls).toEqual([
        ["removeGroup", "s-1", "og-1"],
        ["addGroups", "s-1", { groupIds: ["og-new"] }],
      ]);
    });

    test("after a refused assignment the next save sends only that, or puts the unassigned group back", async () => {
      addGroupsError = new ApiError("refused", { status: 422, code: "KAZ_VAL_123" });
      const refused = await save(withGroups(ids), [...kept, "og-new"], ids).catch((caught: unknown) => caught);
      expect(refused).toBe(addGroupsError);
      expect(opened).toEqual([kept]);

      addGroupsError = null;
      calls = [];
      await save(withGroups(kept), [...kept, "og-new"], kept);
      await save(withGroups(kept), [...kept, "og-1"], kept);
      expect(calls).toEqual([
        ["addGroups", "s-1", { groupIds: ["og-new"] }],
        ["addGroups", "s-1", { groupIds: ["og-1"] }],
      ]);
    });
  });

  test("tells who was added, also when a later call fails, and nobody when the add itself fails", async () => {
    const save = () =>
      saveChatSpace({
        space,
        seen: space,
        onSeen,
        onPeopleAdded,
        values: { name: "Korur", memberIds: ["u-2"], groupIds: [...openedGroupIds, "og-3"] },
        openedGroupIds,
        onOpenedGroups,
      }).catch((caught: unknown) => caught);
    addGroupsError = new Error("refused");
    expect(await save()).toBe(addGroupsError);
    expect(added).toEqual([["u-2"]]);

    addMembersError = new Error("refused");
    expect(await save()).toBe(addMembersError);
    expect(added).toEqual([["u-2"]]);
  });

  test("leaves alone what someone else assigned or unassigned while the dialog was open", async () => {
    await saveChatSpace({
      space,
      seen: space,
      onSeen,
      onPeopleAdded,
      values: { name: "Korur", memberIds: [], groupIds: ["og-1", "og-5"] },
      openedGroupIds: ["og-1", "og-5"],
      onOpenedGroups,
    });

    expect(calls).toEqual([]);
  });

  const rename = (now: ChatSpaceResponse = space) =>
    saveChatSpace({
      space: now,
      seen: space,
      onSeen,
      onPeopleAdded,
      values: { name: "Mine", memberIds: ["u-1"], groupIds: openedGroupIds },
      openedGroupIds,
      onOpenedGroups,
    });
  const outdated = () => new ApiError("outdated", { status: 409, code: "KAZ_STA_049" });

  test("goes on from the version the rename returned", async () => {
    await rename();

    expect(seen).toEqual([{ name: "Mine", version: 4 }]);
  });

  test("sends the version the admin saw, also when the list has a newer one", async () => {
    await rename({ ...space, name: "Theirs", version: 7 });

    expect(calls[0]).toEqual(["rename", "s-1", { name: "Mine", version: 3 }]);
  });

  test("does not undo another admin's rename when only the people changed", async () => {
    await saveChatSpace({
      space: { ...space, name: "Theirs", version: 7 },
      seen: space,
      onSeen,
      onPeopleAdded,
      values: { name: "Korur", memberIds: ["u-1"], groupIds: openedGroupIds },
      openedGroupIds,
      onOpenedGroups,
    });

    expect(calls).toEqual([["addMembers", "s-1", { userIds: ["u-1"] }]]);
  });

  test("an outdated rename loads the space again, tells its name and saves nothing else", async () => {
    renameError = outdated();
    listed = [{ ...space, name: "Theirs", version: 7 }];

    const error = await rename().catch((caught: unknown) => caught);

    expect(error).toBeInstanceOf(ChatNameChangedError);
    expect((error as InstanceType<typeof ChatNameChangedError>).current.name).toBe("Theirs");
    expect(seen).toEqual([{ name: "Theirs", version: 7 }]);
    expect(calls.map(([name]) => name)).toEqual(["rename", "list"]);
  });

  test("keeps the server's refusal when the space is gone or the refusal is another one", async () => {
    renameError = outdated();
    expect(await rename().catch((caught: unknown) => caught)).toBe(renameError);

    renameError = new ApiError("forbidden", { status: 403 });
    expect(await rename().catch((caught: unknown) => caught)).toBe(renameError);
    expect(seen).toEqual([]);
  });
});

describe("isChatLayoutOutdated", () => {
  test("is true for a layout made from an old copy of the space and false for another refusal", () => {
    const refusal = (code?: string) => new ApiError("refused", { status: 409, code });
    expect(["KAZ_STA_048", "KAZ_STA_049"].map((code) => isChatLayoutOutdated(refusal(code)))).toEqual([true, true]);
    expect(isChatLayoutOutdated(refusal("GEN_VAL_001"))).toBe(false);
    expect(isChatLayoutOutdated(refusal())).toBe(false);
    expect(isChatLayoutOutdated(new Error("offline"))).toBe(false);
  });
});
