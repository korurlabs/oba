import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";

// The API module is replaced so that the calls of a save are recorded.
let calls: unknown[][];
let refusal: Error | null;
let listed: { id: string; name: string; version: number }[];
const actualApi = { ...(await import("../api")) };
mock.module("../api", () => ({
  ...actualApi,
  createChatSpaceGroup: async (...args: unknown[]) => {
    calls.push(["create", ...args]);
    return { data: { id: "s-1" } };
  },
  renameChatSpaceGroup: async (...args: unknown[]) => {
    calls.push(["rename", ...args]);
    if (refusal) throw refusal;
    return { data: { id: "s-1" } };
  },
  listChatSpaces: async () => ({ data: [{ groups: [] }, { groups: listed }] }),
}));
afterAll(() => {
  mock.module("../api", () => actualApi);
});

const { ChatNameChangedError, saveChatSpaceGroup } = await import("./use-chat-space-mutations");

const rename = () =>
  saveChatSpaceGroup({ spaceId: "s-1", group: { id: "g-1", version: 2 }, name: " Mine " }).catch((caught: unknown) => caught);

beforeEach(() => {
  calls = [];
  refusal = null;
  listed = [];
});

describe("saveChatSpaceGroup", () => {
  test("creates a group in the space and renames one with the version the admin saw, both trimmed", async () => {
    await saveChatSpaceGroup({ spaceId: "s-1", name: " New " });
    await rename();

    expect(calls).toEqual([
      ["create", "s-1", { name: "New" }],
      ["rename", "g-1", { name: "Mine", version: 2 }],
    ]);
  });

  test("an outdated version tells the group's name and version now", async () => {
    refusal = new ApiError("outdated", { status: 409, code: "KAZ_STA_051" });
    listed = [{ id: "g-1", name: "Theirs", version: 5 }];

    const error = await rename();

    expect(error).toBeInstanceOf(ChatNameChangedError);
    expect((error as InstanceType<typeof ChatNameChangedError>).current).toMatchObject({ name: "Theirs", version: 5 });
  });

  test("keeps the server's refusal when the group is gone or the refusal is another one", async () => {
    refusal = new ApiError("outdated", { status: 409, code: "KAZ_STA_051" });
    expect(await rename()).toBe(refusal);

    refusal = new ApiError("forbidden", { status: 403 });
    listed = [{ id: "g-1", name: "Theirs", version: 5 }];
    expect(await rename()).toBe(refusal);
  });
});
