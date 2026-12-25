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
    { id: "g1", version: 5, name: "One", position: 0 },
    { id: "g2", version: 6, name: "Two", position: 1 },
  ],
  organizationGroups: [],
  memberIds: [],
  users: {},
  createdAt: "2026-12-22T00:00:00Z",
};

/** Every channel has a version of its own, so a mixed-up one shows. */
const VERSIONS: Record<string, number> = { a: 1, b: 2, c: 3, d: 4 };
const placed = (...ids: string[]) => ids.map((id) => ({ channelId: id, version: VERSIONS[id] ?? 0 }));

function channel(id: string, spaceGroupId: string | null, position: number): ChatChannelResponse {
  return {
    id,
    version: VERSIONS[id] ?? 0,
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
  channels: placed("a", "b"),
  groups: [
    { spaceGroupId: "g1", version: 5, channels: placed("c", "d") },
    { spaceGroupId: "g2", version: 6, channels: [] },
  ],
};

describe("chatSpaceLayout", () => {
  it("lists the ungrouped channels and every group with its channels, in order and with their versions", () => {
    expect(chatSpaceLayout(space, channels)).toEqual(layout);
  });
});

describe("moveInChatSpaceLayout", () => {
  it("reorders channels inside one list", () => {
    expect(moveInChatSpaceLayout(layout, "d", "c")?.groups[0]?.channels).toEqual(placed("d", "c"));
    expect(moveInChatSpaceLayout(layout, "a", "b")?.channels).toEqual(placed("b", "a"));
  });

  it("moves a channel into another group at the channel it is dropped on", () => {
    const moved = moveInChatSpaceLayout(layout, "a", "d");
    expect(moved?.channels).toEqual(placed("b"));
    expect(moved?.groups[0]?.channels).toEqual(placed("c", "a", "d"));
  });

  it("puts a channel dropped on a group heading or the top area last there", () => {
    expect(moveInChatSpaceLayout(layout, "a", chatLayoutGroupId("g2"))?.groups[1]?.channels).toEqual(placed("a"));
    const ungrouped = moveInChatSpaceLayout(layout, "c", CHAT_LAYOUT_TOP);
    expect(ungrouped?.channels).toEqual(placed("a", "b", "c"));
    expect(ungrouped?.groups[0]?.channels).toEqual(placed("d"));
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
