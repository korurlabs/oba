import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";

// Only the member list and the reader, a guest, are replaced; the lines and their texts are real.
const actualMessages = { ...(await import("../hooks/use-chat-messages")) };
mock.module("../hooks/use-chat-messages", () => ({
  ...actualMessages,
  useChatOrganizationId: () => "org",
  useChatMembers: () => ({
    data: [
      { userId: "ada", firstName: "Ada", lastName: "Lovelace", email: "ada@example.com" },
      { userId: "can", firstName: "Can", lastName: "Demir", email: "can@example.com" },
    ],
  }),
}));
const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualMe,
  useGetMe: () => ({ data: { data: { organizations: [{ id: "org", role: "GUEST" }] } } }),
}));
afterAll(() => {
  mock.module("../hooks/use-chat-messages", () => actualMessages);
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
});

const { chatMentionTrigger, ChatComposer, ChatTypingLine } = await import("./chat-composer");

const text = (node: ReactNode) =>
  renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {node}
    </NextIntlClientProvider>,
  ).replace(/<[^>]+>/g, "");
const typing = (...userIds: string[]) => text(<ChatTypingLine userIds={userIds} />);

describe("ChatTypingLine", () => {
  test("names who is typing", () => {
    expect(typing("ada")).toBe("Ada Lovelace is typing…");
    expect(typing("ada", "can")).toBe("Ada Lovelace and Can Demir are typing…");
    expect(typing("gone")).toBe("Someone is typing…");
  });

  test("names nobody when several people type, and is empty when nobody does", () => {
    expect(typing("ada", "can", "gone")).toBe("Several people are typing…");
    expect(typing()).toBe("");
  });
});

describe("ChatComposer for a guest", () => {
  const none = () => undefined;
  const notice = (direct?: boolean) =>
    text(
      <ChatComposer
        threadId={null}
        placeholder=""
        replyTo={null}
        onCancelReply={none}
        editing={null}
        onEditDone={none}
        typingUserIds={[]}
        direct={direct}
      />,
    );

  test("says what a guest may do, in the words of the place", () => {
    expect(notice()).toBe("Guests can read the channel but cannot write in it.");
    expect(notice(true)).toBe("Guests can read this conversation but cannot write in it.");
  });
});

describe("chatMentionTrigger", () => {
  test("starts a new word, where the member list opens", () => {
    expect(chatMentionTrigger("")).toBe("@");
    expect(chatMentionTrigger("hello ")).toBe("@");
    expect(chatMentionTrigger("hello")).toBe(" @");
  });
});
