import { afterAll, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import type { UseDateFormat } from "@oba/shared/i18n/use-date-format";
import en from "@/locales/en.json";
import type { PullRequestShareResponse } from "@/features/pull-requests/schemas";
import type { ChatMessageResponse } from "../schemas";

// The organization, the reader, the links and the dates are stand-ins; the message, the card and the messages are real.
const actualChatMessages = { ...(await import("@/features/chat/hooks/use-chat-messages")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualGetMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };

mock.module("@/features/chat/hooks/use-chat-messages", () => ({
  ...actualChatMessages,
  useChatOrganizationId: () => "org-1",
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ children, href }: { children: React.ReactNode; href: string }) => <a href={href}>{children}</a>,
}));
mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualGetMe,
  useGetMe: () => ({ data: { data: { id: "u-reader", organizations: [{ id: "org-1", role: "MEMBER" }] } } }),
}));
afterAll(() => {
  mock.module("@/features/chat/hooks/use-chat-messages", () => actualChatMessages);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualGetMe);
});

const { ChatMessage } = await import("./chat-message");

const dates = {
  formatDate: () => "30 Nov",
  formatDateTime: () => "30 Nov 09:00",
  formatDay: () => "30 Nov",
  formatTime: () => "09:00",
} as unknown as UseDateFormat;

const share: PullRequestShareResponse = {
  id: "s1",
  authorId: "u-author",
  authorKind: "HUMAN",
  repositoryFullName: "acme/api",
  number: 42,
  title: "Add the export",
  url: "https://github.com/acme/api/pull/42",
  githubAuthorLogin: "octo-author",
  headRef: "feat/export",
  baseRef: "main",
  ticketKey: null,
  linkedTicket: null,
  status: "IN_REVIEW",
  note: null,
  reviewers: [],
  relatedTickets: [],
  createdAt: "2026-11-30T09:00:00Z",
  editedAt: null,
  summaryText: "Add the export",
};

function shareMessage(pullRequestShare: PullRequestShareResponse): ChatMessageResponse {
  return {
    id: "m1",
    organizationId: "org-1",
    channelId: "c-pull-requests",
    threadId: null,
    dailyUpdateId: null,
    pullRequestShareId: pullRequestShare.id,
    deleted: false,
    author: { userId: "u-author", email: "author@example.com", firstName: "Ada", lastName: "Lovelace" },
    content: "",
    createdAt: "2026-11-30T09:00:00Z",
    editedAt: null,
    pinnedAt: null,
    clientNonce: null,
    replyTo: null,
    mentionedUserIds: [],
    mentionsEveryone: false,
    mentionsHere: false,
    mentionsMe: false,
    repliesToMe: false,
    ticketRefs: [],
    linkedTickets: [],
    attachments: [],
    reactions: [],
    thread: null,
    dailyUpdate: null,
    pullRequestShare,
    systemEvent: null,
    systemUserIds: [],
    forwarded: false,
    users: {},
    version: "2026-11-30T09:00:00Z",
  };
}

function render(message: ChatMessageResponse): string {
  return renderToStaticMarkup(
    <QueryClientProvider client={new QueryClient()}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <ChatMessage
          message={message}
          meId="u-reader"
          dates={dates}
          grouped={false}
          highlighted={false}
          onJumpTo={() => {}}
        />
      </NextIntlClientProvider>
    </QueryClientProvider>,
  );
}

const agentBadge = `${en.kazan.agents.badge}</span>`;

describe("ChatMessage with a pull request share", () => {
  test("marks a share an agent posted with the agent badge and the bot avatar", () => {
    const html = render(shareMessage({ ...share, authorKind: "AGENT" }));
    expect(html).toContain(agentBadge);
    expect(html).toContain("lucide-bot");
  });

  test("shows a person's share without an agent mark", () => {
    const html = render(shareMessage(share));
    expect(html).toContain("Ada Lovelace");
    expect(html).not.toContain(agentBadge);
    expect(html).not.toContain("lucide-bot");
  });
});

describe("ChatMessage that answers another message", () => {
  const id = "aaaaaaaa-0000-4000-8000-000000000001";
  const quoteOf = (snippet: string) =>
    render({
      ...shareMessage(share),
      pullRequestShareId: null,
      pullRequestShare: null,
      content: "Agreed",
      replyTo: { messageId: "m0", deleted: false, authorId: null, snippet, attachments: [] },
    });

  test("names the items of the quote that the server left as tokens", () => {
    const html = quoteOf(`Read <#kalkan_page:${id}> and <#ticket:${id}>`);
    expect(html).toContain("Read #Linked item and #unknown ticket");
    expect(html).not.toContain(id);
  });

  test("keeps a user token and a token inside code in the quote", () => {
    const html = quoteOf(`<@${id}> wrote \`<#kalkan_page:${id}>\``);
    expect(html).toContain(`&lt;@${id}&gt; wrote \`&lt;#kalkan_page:${id}&gt;\``);
  });
});
