import { describe, expect, test } from "bun:test";
import { ChatChannelPurpose, ChatChannelType, type ChatChannelResponse } from "../schemas";
import { chatRouteChannel, defaultChatChannel, isChatServedChannel } from "./chat-route";

const channel = (
  slug: string,
  purpose: ChatChannelResponse["purpose"] = ChatChannelPurpose.GENERAL,
  member = true
) => ({ id: `id-${slug}`, slug, type: ChatChannelType.TEXT, purpose, member }) as ChatChannelResponse;

const updates = channel("updates", ChatChannelPurpose.DAILY_UPDATES);
const pulls = channel("pulls", ChatChannelPurpose.PULL_REQUESTS);
const hidden = channel("hidden", ChatChannelPurpose.GENERAL, false);
const general = channel("general");
const releases = channel("releases");
const channels = [updates, pulls, hidden, general, releases];

describe("isChatServedChannel", () => {
  test("only a GENERAL channel is served", () => {
    expect(channels.filter(isChatServedChannel)).toEqual([hidden, general, releases]);
  });
});

describe("chatRouteChannel", () => {
  test("finds the channel of the slug, also one the reader cannot read", () => {
    expect(chatRouteChannel("/chats/releases", channels)).toBe(releases);
    expect(chatRouteChannel("/chats/hidden", channels)).toBe(hidden);
  });

  test("names no channel of Kazan", () => {
    expect(chatRouteChannel("/chats/updates", channels)).toBeUndefined();
    expect(chatRouteChannel("/chats/pulls", channels)).toBeUndefined();
  });

  test("names none on another path or for an unknown slug", () => {
    for (const path of ["/chats", "/chats/", "/chats/general/more", "/other/general", "/chats/gone"]) {
      expect(chatRouteChannel(path, channels)).toBeUndefined();
    }
  });
});

describe("defaultChatChannel", () => {
  const saved = (ids: string[]) => ({ chatChannelOrder: { "org-1": ids } });

  test("is the first channel in server order that Chat serves and the reader reads", () => {
    expect(defaultChatChannel(channels, null, "org-1")).toBe(general);
  });

  test("follows the saved order of this organization, past channels it cannot open", () => {
    const order = saved([updates.id, hidden.id, releases.id]);
    expect(defaultChatChannel(channels, order, "org-1")).toBe(releases);
    expect(defaultChatChannel(channels, order, "org-2")).toBe(general);
  });

  test("never is a voice channel, which holds no messages to open", () => {
    const lounge = { ...channel("lounge"), type: ChatChannelType.VOICE };
    expect(defaultChatChannel([lounge, general], saved([lounge.id]), "org-1")).toBe(general);
    expect(defaultChatChannel([lounge], null, "org-1")).toBeUndefined();
  });

  test("is undefined when no channel can be opened", () => {
    expect(defaultChatChannel([updates, pulls, hidden], null, "org-1")).toBeUndefined();
  });
});
