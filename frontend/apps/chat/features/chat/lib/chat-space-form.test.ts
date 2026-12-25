import { describe, expect, test } from "bun:test";
import {
  chatChannelFormSchema,
  chatSpaceFormSchema,
  chatSpaceCreateRequestSchema,
  chatSpaceGroupFormSchema,
  type ChatChannelResponse,
} from "../schemas";
import {
  CHAT_NO_SPACE_GROUP,
  chatChannelFormValues,
  chatChannelRequest,
  chatSpaceGroupChanges,
  chatSpaceHasChannels,
  mergeChatChannelForm,
} from "./chat-space-form";

const channel = {
  id: "c-1",
  name: "lounge",
  type: "TEXT",
  spaceId: "s-1",
  spaceGroupId: "g-1",
  topic: "Coffee",
  purpose: "GENERAL",
} as ChatChannelResponse;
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

describe("chatChannelFormValues", () => {
  test("shows no group and no topic as the form's own empty values", () => {
    expect(chatChannelFormValues({ ...channel, spaceGroupId: null, topic: null })).toEqual({
      name: "lounge",
      type: "TEXT",
      spaceId: "s-1",
      spaceGroupId: CHAT_NO_SPACE_GROUP,
      topic: "",
    });
  });
});

describe("mergeChatChannelForm", () => {
  const seen = chatChannelFormValues(channel);
  const current = { ...channel, name: "cafe", spaceGroupId: "g-9", topic: "Tea" };

  test("an unedited field takes the new value and an edited one stays", () => {
    expect(mergeChatChannelForm({ ...seen, name: "bar" }, channel, current)).toEqual({
      ...seen,
      name: "bar",
      spaceGroupId: "g-9",
      topic: "Tea",
    });
    expect(mergeChatChannelForm({ ...seen, topic: "" }, channel, current)).toMatchObject({ name: "cafe", topic: "" });
  });

  test("an edited space keeps its own group, also when that group is none", () => {
    const edited = { ...seen, spaceId: "s-2", spaceGroupId: CHAT_NO_SPACE_GROUP };
    const ungrouped = { ...channel, spaceGroupId: null };
    expect(mergeChatChannelForm(edited, ungrouped, current)).toMatchObject({
      spaceId: "s-2",
      spaceGroupId: CHAT_NO_SPACE_GROUP,
    });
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
    });
  });
});

describe("form validation matches the server", () => {
  test("a new space always names its groups, an empty list for none", () => {
    expect(chatSpaceCreateRequestSchema.safeParse({ name: "a", memberIds: [], groupIds: [] }).success).toBe(true);
    expect(chatSpaceCreateRequestSchema.safeParse({ name: "a", memberIds: [] }).success).toBe(false);
  });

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

  test("a space save takes at most 200 member ids and the space has at most 50 groups", () => {
    expect(chatSpaceFormSchema.safeParse({ name: "a", memberIds: ids(200), groupIds: ids(50) }).success).toBe(true);
    expect(chatSpaceFormSchema.safeParse({ name: "a", memberIds: ids(201), groupIds: [] }).success).toBe(false);
    expect(chatSpaceFormSchema.safeParse({ name: "a", memberIds: [], groupIds: ids(51) }).success).toBe(false);
  });
});
