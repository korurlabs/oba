import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import type { ChatChannelResponse, ChatChannelUpdateRequest } from "../schemas";

// The API module is replaced: an update is refused with `refusal`, the list answers `listed`.
let refusal: Error | null;
let listed: ChatChannelResponse[];
const actualApi = { ...(await import("../api")) };
mock.module("../api", () => ({
  ...actualApi,
  updateChatChannel: async (id: string, data: ChatChannelUpdateRequest) => {
    if (refusal) throw refusal;
    return { data: { id, ...data } };
  },
  listChatChannels: async () => ({ data: listed }),
}));
afterAll(() => {
  mock.module("../api", () => actualApi);
});

const { ChatChannelChangedError, saveChatChannel } = await import("./use-chat-channels");

const data: ChatChannelUpdateRequest = {
  name: "bar",
  purpose: "GENERAL",
  spaceId: "s-1",
  spaceGroupId: null,
  topic: null,
  version: 3,
};
const save = () => saveChatChannel({ channelId: "c-1", data }).catch((caught: unknown) => caught);

beforeEach(() => {
  refusal = null;
  listed = [];
});

describe("saveChatChannel", () => {
  test("returns the saved channel", async () => {
    expect(await save()).toMatchObject({ id: "c-1", version: 3 });
  });

  test("an outdated version tells how the channel is now", async () => {
    refusal = new ApiError("outdated", { status: 409, code: "KAZ_STA_050" });
    listed = [{ id: "c-1", name: "cafe", version: 7 } as ChatChannelResponse];

    const error = await save();

    expect(error).toBeInstanceOf(ChatChannelChangedError);
    expect((error as InstanceType<typeof ChatChannelChangedError>).channel).toMatchObject({ name: "cafe", version: 7 });
  });

  test("keeps the server's refusal when the channel is gone or the refusal is another one", async () => {
    refusal = new ApiError("outdated", { status: 409, code: "KAZ_STA_050" });
    expect(await save()).toBe(refusal);

    refusal = new ApiError("taken", { status: 409, code: "KAZ_STA_016" });
    listed = [{ id: "c-1" } as ChatChannelResponse];
    expect(await save()).toBe(refusal);
  });
});
