import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import { ChatChannelPurpose, type ChatChannelResponse, type ChatMemberResponse } from "../schemas";

// The open channel and its members are replaced; the list, its texts and the
// messages are real.
let channels: ChatChannelResponse[];

const blockedMember: ChatMemberResponse = {
  userId: "u-blocked",
  firstName: "Ayse",
  lastName: "Yilmaz",
  email: "ayse@example.com",
  role: "MEMBER",
  online: false,
  chatAccess: false,
};

const allowedMember: ChatMemberResponse = {
  userId: "u-allowed",
  firstName: "Can",
  lastName: "Demir",
  email: "can@example.com",
  role: "MEMBER",
  online: false,
  chatAccess: true,
};

const actualChannels = { ...(await import("../hooks/use-chat-channels")) };
const actualMessages = { ...(await import("../hooks/use-chat-messages")) };

mock.module("../hooks/use-chat-channels", () => ({
  ...actualChannels,
  useChatReadableChannelId: () => "c-open",
  useChatChannels: () => ({ data: channels, isError: false, refetch: () => undefined }),
}));
mock.module("../hooks/use-chat-messages", () => ({
  ...actualMessages,
  useChatMembers: () => ({ data: [blockedMember, allowedMember], isLoading: false, isError: false, refetch: () => undefined }),
}));
afterAll(() => {
  mock.module("../hooks/use-chat-channels", () => actualChannels);
  mock.module("../hooks/use-chat-messages", () => actualMessages);
});
afterEach(cleanup);

const { ChatMentionList } = await import("./chat-mention-list");

const tAccess = en.memberAccess;

async function openList(): Promise<Screen> {
  const screen = await renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <ChatMentionList query="" onSelect={() => undefined} />
    </NextIntlClientProvider>
  );
  await screen.settle();
  return screen;
}

function blockedRow(screen: Screen) {
  return screen.byAttribute("aria-disabled", "true")[0];
}

beforeEach(() => {
  channels = [];
});

describe("ChatMentionList blocked member", () => {
  test("in a general channel the row and its tooltip name Chat", async () => {
    channels = [{ id: "c-open", purpose: ChatChannelPurpose.GENERAL }] as ChatChannelResponse[];
    const screen = await openList();
    const row = blockedRow(screen);
    expect(row?.text).toContain(`(${tAccess.noChatAccess})`);
    expect(row?.attribute("title")).toBe(tAccess.noChatAccessHint);
  });

  test("in a direct conversation the row and its tooltip name Chat", async () => {
    channels = [{ id: "c-other", purpose: ChatChannelPurpose.GENERAL }] as ChatChannelResponse[];
    const screen = await openList();
    const row = blockedRow(screen);
    expect(row?.text).toContain(`(${tAccess.noChatAccess})`);
    expect(row?.attribute("title")).toBe(tAccess.noChatAccessHint);
  });

  test("only the member without Chat access is blocked", async () => {
    channels = [{ id: "c-open", purpose: ChatChannelPurpose.GENERAL }] as ChatChannelResponse[];
    const screen = await openList();
    const blocked = screen.byAttribute("aria-disabled", "true");
    expect(blocked).toHaveLength(1);
    expect(blocked[0]?.text).toContain("Ayse Yilmaz");
  });
});
