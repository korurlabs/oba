import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";

// Only the member list is replaced; the line and its texts are real.
const actualMessages = { ...(await import("../hooks/use-chat-messages")) };
mock.module("../hooks/use-chat-messages", () => ({
  ...actualMessages,
  useChatMembers: () => ({
    data: [
      { userId: "ada", firstName: "Ada", lastName: "Lovelace", email: "ada@example.com" },
      { userId: "can", firstName: "Can", lastName: "Demir", email: "can@example.com" },
    ],
  }),
}));
afterAll(() => {
  mock.module("../hooks/use-chat-messages", () => actualMessages);
});

const { chatMentionTrigger, ChatTypingLine } = await import("./chat-composer");

/** The text of the line, as the reader sees it. */
async function typing(...userIds: string[]): Promise<string | undefined> {
  const screen = await renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <ChatTypingLine userIds={userIds} />
    </NextIntlClientProvider>,
  );
  const text = screen.byTag("p")[0]?.text;
  await cleanup();
  return text;
}

describe("ChatTypingLine", () => {
  test("names who is typing", async () => {
    expect(await typing("ada")).toBe("Ada Lovelace is typing…");
    expect(await typing("ada", "can")).toBe("Ada Lovelace and Can Demir are typing…");
    expect(await typing("gone")).toBe("Someone is typing…");
  });

  test("names nobody when several people type, and is empty when nobody does", async () => {
    expect(await typing("ada", "can", "gone")).toBe("Several people are typing…");
    expect(await typing()).toBe("");
  });
});

describe("chatMentionTrigger", () => {
  test("starts a new word, where the member list opens", () => {
    expect(chatMentionTrigger("")).toBe("@");
    expect(chatMentionTrigger("hello ")).toBe("@");
    expect(chatMentionTrigger("hello")).toBe(" @");
  });
});
