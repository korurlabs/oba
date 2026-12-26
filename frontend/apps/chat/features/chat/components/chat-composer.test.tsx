import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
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

/** The text a part shows, as the reader sees it; the typing line is there also when it is empty. */
async function text(node: ReactNode): Promise<string> {
  const screen = await renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {node}
    </NextIntlClientProvider>,
  );
  const shown = screen
    .byTag("p")
    .map((paragraph) => paragraph.text)
    .join("");
  await cleanup();
  return shown;
}
const typing = (...userIds: string[]) => text(<ChatTypingLine userIds={userIds} />);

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

  test("says what a guest may do, in the words of the place", async () => {
    expect(await notice()).toBe("Guests can read the channel but cannot write in it.");
    expect(await notice(true)).toBe("Guests can read this conversation but cannot write in it.");
  });
});

describe("chatMentionTrigger", () => {
  test("starts a new word, where the member list opens", () => {
    expect(chatMentionTrigger("")).toBe("@");
    expect(chatMentionTrigger("hello ")).toBe("@");
    expect(chatMentionTrigger("hello")).toBe(" @");
  });
});
