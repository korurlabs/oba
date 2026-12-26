import { beforeEach, describe, expect, mock, test } from "bun:test";
import { HOME_PATH } from "../lib/chat-route";
import type { ChatChannelResponse } from "../schemas";

const ORG_ID = "00000000-0000-4000-8000-000000000001";
const CHANNEL_ID = "00000000-0000-4000-8000-000000000201";

const redirect = mock((_target: { href: string; locale: string }) => {});
const listChatChannels = mock(async (): Promise<unknown> => ({ success: true, data: [] }));
let session: unknown;

mock.module("@oba/shared/libs/auth", () => ({ auth: async () => session }));
mock.module("@oba/shared/libs/i18n/navigation", () => ({ redirect }));
mock.module("@oba/shared/features/users/api/prefetch-me", () => ({ prefetchMe: async () => {} }));
mock.module("@/components/layout/kazan-access-server", () => ({
  isKazanClosedOnServer: async () => false,
}));
mock.module("./chat-view", () => ({ ChatView: () => null }));
mock.module("../api", () => ({
  listChatChannels,
  getChatUnread: async () => ({}),
  listChannelMessages: async () => ({}),
  requireChatData: (response: { data: unknown }) => response.data,
}));

const { resolvePurposeChannel } = await import("./chat-route-page");

function answerWith(channel: Partial<ChatChannelResponse>) {
  listChatChannels.mockResolvedValue({
    success: true,
    data: [{ id: CHANNEL_ID, purpose: "DAILY_UPDATES", member: true, ...channel }],
  });
}

describe("the channel of the updates and pull requests pages", () => {
  beforeEach(() => {
    redirect.mockClear();
    session = { accessToken: "token", user: { defaultOrganizationId: ORG_ID } };
  });

  test("is the organization's channel of that purpose", async () => {
    answerWith({});

    expect(await resolvePurposeChannel("DAILY_UPDATES", "en")).toBe(CHANNEL_ID);
    expect(redirect).not.toHaveBeenCalled();
  });

  test("sends a reader who is not on the channel to the home page", async () => {
    answerWith({ member: false });

    await resolvePurposeChannel("DAILY_UPDATES", "tr");

    expect(redirect).toHaveBeenCalledWith({ href: HOME_PATH, locale: "tr" });
  });

  test("sends the reader to the home page when the organization has no such channel", async () => {
    answerWith({});

    expect(await resolvePurposeChannel("PULL_REQUESTS", "en")).toBeUndefined();
    expect(redirect).toHaveBeenCalledWith({ href: HOME_PATH, locale: "en" });
  });

  test("stays open on the server while the channels are unknown", async () => {
    session = null;

    expect(await resolvePurposeChannel("DAILY_UPDATES", "en")).toBeUndefined();
    expect(redirect).not.toHaveBeenCalled();
  });
});
