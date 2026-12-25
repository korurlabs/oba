import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import type { ChatSpaceResponse } from "../schemas";

// The API module is replaced so that the calls of a save are recorded in order.
let calls: unknown[][];
let renameError: Error | null;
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
  addChatSpaceMembers: record("addMembers"),
  addChatSpaceOrganizationGroups: record("addGroups"),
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

beforeEach(() => {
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
      values: { name: " Korur ", memberIds: [], groupIds: ["og-2", "og-1"] },
      openedGroupIds,
    });

    expect(calls).toEqual([]);
  });

  test("renames, adds people, assigns new groups in one call and unassigns removed ones one by one", async () => {
    await saveChatSpace({
      space,
      seen: space,
      onSeen,
      values: { name: " Korurtay ", memberIds: ["u-1"], groupIds: ["og-1", "og-3", "og-4"] },
      openedGroupIds,
    });

    expect(calls).toEqual([
      ["rename", "s-1", { name: "Korurtay", version: 3 }],
      ["addMembers", "s-1", { userIds: ["u-1"] }],
      ["addGroups", "s-1", { groupIds: ["og-3", "og-4"] }],
      ["removeGroup", "s-1", "og-2"],
    ]);
  });

  test("leaves alone what someone else assigned or unassigned while the dialog was open", async () => {
    await saveChatSpace({
      space,
      seen: space,
      onSeen,
      values: { name: "Korur", memberIds: [], groupIds: ["og-1", "og-5"] },
      openedGroupIds: ["og-1", "og-5"],
    });

    expect(calls).toEqual([]);
  });

  const rename = (now: ChatSpaceResponse = space) =>
    saveChatSpace({
      space: now,
      seen: space,
      onSeen,
      values: { name: "Mine", memberIds: ["u-1"], groupIds: openedGroupIds },
      openedGroupIds,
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
      values: { name: "Korur", memberIds: ["u-1"], groupIds: openedGroupIds },
      openedGroupIds,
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
