import { describe, expect, test } from "bun:test";
import {
  chatChannelFormSchema,
  chatSpaceFormSchema,
  chatSpaceGroupFormSchema,
  type ChatChannelResponse,
} from "../schemas";
import {
  CHAT_NO_SPACE_GROUP,
  chatChannelRequest,
  chatSpaceGroupChanges,
  chatSpaceHasChannels,
} from "./chat-space-form";

const channel = { id: "c-1", spaceId: "s-1", spaceGroupId: "g-1", purpose: "GENERAL" } as ChatChannelResponse;
const ids = (count: number) => Array.from({ length: count }, (_, index) => `id-${index}`);

describe("chatSpaceGroupChanges", () => {
  test("assigns the new groups and unassigns the dropped ones", () => {
    expect(chatSpaceGroupChanges(["a", "b"], ["b", "c"])).toEqual({ add: ["c"], remove: ["a"] });
  });
});

describe("chatSpaceHasChannels", () => {
  test("is true only while a channel is in the space", () => {
    expect(chatSpaceHasChannels("s-1", [channel])).toBe(true);
    expect(chatSpaceHasChannels("s-2", [channel])).toBe(false);
  });
});

describe("chatChannelRequest", () => {
  test("trims, sends no group and an empty topic as null, and keeps the channel's purpose", () => {
    const values = { name: " a ", type: "TEXT" as const, spaceId: "s-2", spaceGroupId: CHAT_NO_SPACE_GROUP, topic: "  " };
    expect(chatChannelRequest(values, { ...channel, purpose: "DAILY_UPDATES" })).toEqual({
      name: "a",
      purpose: "DAILY_UPDATES",
      spaceId: "s-2",
      spaceGroupId: null,
      topic: null,
      clearSpaceGroup: true,
    });
  });

  test("clears the group only when a grouped channel leaves it", () => {
    const values = { name: "a", type: "TEXT" as const, spaceId: "s-1", spaceGroupId: CHAT_NO_SPACE_GROUP, topic: "" };
    expect(chatChannelRequest(values, undefined).clearSpaceGroup).toBeUndefined();
    expect(chatChannelRequest(values, { ...channel, spaceGroupId: null }).clearSpaceGroup).toBeUndefined();
    expect(chatChannelRequest({ ...values, spaceGroupId: "g-2" }, channel).clearSpaceGroup).toBeUndefined();
    expect(chatChannelRequest(values, channel).clearSpaceGroup).toBe(true);
  });
});

describe("form validation matches the server", () => {
  test("names are required, trimmed and at most 80 characters", () => {
    expect(chatSpaceGroupFormSchema.safeParse({ name: "   " }).success).toBe(false);
    expect(chatSpaceGroupFormSchema.safeParse({ name: "x".repeat(81) }).success).toBe(false);
    expect(chatSpaceGroupFormSchema.parse({ name: ` ${"x".repeat(80)} ` }).name).toHaveLength(80);
  });

  test("a topic is at most 250 characters and a channel needs a space", () => {
    const base = { name: "a", type: "TEXT", spaceId: "s-1", spaceGroupId: CHAT_NO_SPACE_GROUP, topic: "x".repeat(250) };
    expect(chatChannelFormSchema.safeParse(base).success).toBe(true);
    expect(chatChannelFormSchema.safeParse({ ...base, topic: "x".repeat(251) }).success).toBe(false);
    expect(chatChannelFormSchema.safeParse({ ...base, spaceId: "" }).success).toBe(false);
  });

  test("a space save takes at most 200 member ids and 200 group ids", () => {
    expect(chatSpaceFormSchema.safeParse({ name: "a", memberIds: ids(200), groupIds: ids(200) }).success).toBe(true);
    expect(chatSpaceFormSchema.safeParse({ name: "a", memberIds: ids(201), groupIds: [] }).success).toBe(false);
    expect(chatSpaceFormSchema.safeParse({ name: "a", memberIds: [], groupIds: ids(201) }).success).toBe(false);
  });
});
