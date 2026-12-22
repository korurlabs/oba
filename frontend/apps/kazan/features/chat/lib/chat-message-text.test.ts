import { describe, expect, test } from "bun:test";
import en from "@/locales/en.json";
import { chatReplyPreviewOf } from "../components/chat-reply-preview";
import { chatThreadDefaultTitle } from "../components/chat-thread-panel";
import type { ChatMessageResponse } from "../schemas";
import {
  chatMessagePlainText,
  chatMessageSnippet,
  chatMessageText,
  chatSnippetText,
  type ChatTextLabels,
} from "./chat-message-text";

const TICKET = "aaaaaaaa-0000-4000-8000-000000000001";
const REMOVED_TICKET = "aaaaaaaa-0000-4000-8000-000000000002";
const ITEM = "aaaaaaaa-0000-4000-8000-000000000003";
const USER = "aaaaaaaa-0000-4000-8000-000000000004";

const labels: ChatTextLabels = {
  unknownMember: en.chat.message.unknownMember,
  unknownTicket: en.chat.message.unknownTicket,
  linkedItem: en.chat.message.linkedItem,
};

function messageOf(content: string): ChatMessageResponse {
  const ref = { boardId: "b1", ticketTitle: "Export", canOpen: true };
  return {
    id: "m1",
    dailyUpdateId: null,
    pullRequestShareId: null,
    deleted: false,
    author: null,
    content,
    ticketRefs: [
      { ...ref, ticketId: TICKET, ticketKey: "ABC-1" },
      { ...ref, ticketId: null, ticketKey: "ABC-2" },
    ],
    attachments: [],
    users: {
      [USER]: { userId: USER, firstName: "Ada", lastName: "Lovelace", email: null, member: true },
    },
  } as unknown as ChatMessageResponse;
}

const threadTitle = (message: ChatMessageResponse) =>
  chatThreadDefaultTitle(
    message,
    { ...labels, fallback: "Thread", dailyUpdate: () => "Daily update" },
    "en"
  );

const oneLineTexts: [name: string, read: (message: ChatMessageResponse) => string][] = [
  ["the copied text", (message) => chatMessageText(message, labels)],
  ["the plain text", (message) => chatMessagePlainText(message, labels)],
  ["the snippet", (message) => chatMessageSnippet(message, labels, 80)],
  ["the quote of an unsent reply", (message) => chatReplyPreviewOf(message, labels).snippet],
  ["the default thread title", threadTitle],
];

describe.each(oneLineTexts)("%s", (name, read) => {
  test.each([
    ["the key of a ticket in the typed form", `See <#ticket:${TICKET}>`, "See ABC-1"],
    ["the key of a ticket in the older form", `See <#${TICKET.toUpperCase()}>`, "See ABC-1"],
    ["the label of another item", `See <#kalkan_page:${ITEM}>`, "See #Linked item"],
    [
      "the label of a ticket without a snapshot",
      `See <#ticket:${REMOVED_TICKET}>`,
      "See #unknown ticket",
    ],
    ["the same label in the older form", `See <#${REMOVED_TICKET}>`, "See #unknown ticket"],
    ["users and everyone by name", `<@${USER}> <@everyone>`, "@Ada Lovelace @everyone"],
  ])("shows %s", (_, content, expected) => {
    expect(read(messageOf(content))).toBe(expected);
  });

  test("keeps a token inside code literal", () => {
    const token = `<#ticket:${TICKET}>`;
    // The title is cut at 40 characters, so there only the start of the token is left.
    const literal = name === "the default thread title" ? token.slice(0, 39) : token;
    const text = read(messageOf(`\`${token}\``));

    expect(text).toContain(literal);
    expect(text).not.toContain("ABC-1");
  });
});

describe("chatMessageText", () => {
  test("keeps the line breaks around items", () => {
    const message = messageOf(`<#ticket:${TICKET}>\n<#document:${ITEM}>`);

    expect(chatMessageText(message, labels)).toBe("ABC-1\n#Linked item");
  });
});

describe("chatSnippetText", () => {
  test("names the items the server left as tokens, and keeps users and code", () => {
    const code = `\`<#document:${ITEM}>\``;
    const snippet = `<#kalkan_page:${ITEM}> <#ticket:${TICKET}> <#${TICKET}> <@${USER}> ${code}`;

    expect(chatSnippetText(snippet, labels)).toBe(
      `#Linked item #unknown ticket #unknown ticket <@${USER}> ${code}`
    );
  });
});
