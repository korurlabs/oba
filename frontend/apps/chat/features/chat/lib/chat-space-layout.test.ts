import { describe, expect, it } from "bun:test";
import type { ChatChannelResponse, ChatSpaceLayoutRequest, ChatSpaceResponse } from "../schemas";
import { chatSpaceSections } from "./chat-space";
import {
  applyChatSpaceLayout,
  CHAT_LAYOUT_TOP,
  chatLayoutGroupId,
  chatSpaceLayout,
  moveInChatSpaceLayout,
} from "./chat-space-layout";

const space: ChatSpaceResponse = {
  id: "s1",
  version: 0,
  name: "Space",
  position: 0,
  member: true,
  memberCount: 2,
  groups: [
    { id: "g1", name: "One", position: 0 },
    { id: "g2", name: "Two", position: 1 },
  ],
  organizationGroups: [],
  memberIds: [],
  createdAt: "2026-12-22T00:00:00Z",
};

function channel(id: string, spaceGroupId: string | null, position: number): ChatChannelResponse {
  return {
    id,
    name: id,
    slug: id,
    type: "TEXT",
    purpose: "GENERAL",
    visibility: "PUBLIC",
    member: true,
    memberCount: 2,
    spaceId: "s1",
    spaceGroupId,
    position,
    topic: null,
    createdAt: "2026-12-22T00:00:00Z",
  };
}

const channels = [channel("a", null, 0), channel("b", null, 1), channel("c", "g1", 0), channel("d", "g1", 1)];
const layout: ChatSpaceLayoutRequest = {
  channelIds: ["a", "b"],
  groups: [
    { spaceGroupId: "g1", channelIds: ["c", "d"] },
    { spaceGroupId: "g2", channelIds: [] },
  ],
};

describe("chatSpaceLayout", () => {
  it("lists the ungrouped channels and every group with its channels, in order", () => {
    expect(chatSpaceLayout(space, channels)).toEqual(layout);
  });
});

describe("moveInChatSpaceLayout", () => {
  it("reorders channels inside one list", () => {
    expect(moveInChatSpaceLayout(layout, "d", "c")?.groups[0]?.channelIds).toEqual(["d", "c"]);
    expect(moveInChatSpaceLayout(layout, "a", "b")?.channelIds).toEqual(["b", "a"]);
  });

  it("moves a channel into another group at the channel it is dropped on", () => {
    const moved = moveInChatSpaceLayout(layout, "a", "d");
    expect(moved?.channelIds).toEqual(["b"]);
    expect(moved?.groups[0]?.channelIds).toEqual(["c", "a", "d"]);
  });

  it("puts a channel dropped on a group heading or the top area last there", () => {
    expect(moveInChatSpaceLayout(layout, "a", chatLayoutGroupId("g2"))?.groups[1]?.channelIds).toEqual(["a"]);
    const ungrouped = moveInChatSpaceLayout(layout, "c", CHAT_LAYOUT_TOP);
    expect(ungrouped?.channelIds).toEqual(["a", "b", "c"]);
    expect(ungrouped?.groups[0]?.channelIds).toEqual(["d"]);
  });

  it("moves a group to the place of the group it is dropped on, or of a channel in it", () => {
    const order = (moved: ChatSpaceLayoutRequest | null) => moved?.groups.map((group) => group.spaceGroupId);
    expect(order(moveInChatSpaceLayout(layout, chatLayoutGroupId("g2"), chatLayoutGroupId("g1")))).toEqual(["g2", "g1"]);
    expect(order(moveInChatSpaceLayout(layout, chatLayoutGroupId("g2"), "c"))).toEqual(["g2", "g1"]);
  });

  it("moves nothing for a drop on itself, a group on the top area, or an unknown id", () => {
    expect(moveInChatSpaceLayout(layout, "a", "a")).toBeNull();
    expect(moveInChatSpaceLayout(layout, chatLayoutGroupId("g1"), CHAT_LAYOUT_TOP)).toBeNull();
    expect(moveInChatSpaceLayout(layout, chatLayoutGroupId("g1"), "a")).toBeNull();
    expect(moveInChatSpaceLayout(layout, "x", "a")).toBeNull();
    expect(moveInChatSpaceLayout(layout, "c", chatLayoutGroupId("g1"))).toBeNull();
  });
});

describe("applyChatSpaceLayout", () => {
  it("shows a layout before the server confirms it", () => {
    const moved = moveInChatSpaceLayout(layout, "a", chatLayoutGroupId("g2"));
    if (!moved) throw new Error("expected a move");
    const swapped = { ...moved, groups: [...moved.groups].reverse() };
    const applied = applyChatSpaceLayout(space, channels, swapped);
    const sections = chatSpaceSections(applied.space, applied.channels);
    expect(sections.map((section) => [section.group?.id ?? null, section.channels.map((item) => item.id)])).toEqual([
      [null, ["b"]],
      ["g2", ["a"]],
      ["g1", ["c", "d"]],
    ]);
  });
});
