import { afterAll, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import type { PullRequestShareResponse } from "../schemas";

// The organization, the reader's role and the links are stand-ins; the card and the messages are real.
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
  useGetMe: () => ({ data: { data: { id: "u-admin", organizations: [{ id: "org-1", role: "ADMIN" }] } } }),
}));
afterAll(() => {
  mock.module("@/features/chat/hooks/use-chat-messages", () => actualChatMessages);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualGetMe);
});

const { PullRequestShareContent } = await import("./pull-request-message-card");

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

function renderCard(card: PullRequestShareResponse, currentUserId: string): string {
  return renderToStaticMarkup(
    <QueryClientProvider client={new QueryClient()}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <PullRequestShareContent share={card} messageId="m1" authorName="Ada" currentUserId={currentUserId} />
      </NextIntlClientProvider>
    </QueryClientProvider>,
  );
}

describe("PullRequestShareContent", () => {
  test("links every reader to the pull request's human approval", () => {
    const html = renderCard(share, "u-reader");
    expect(html).toContain('href="/pull-requests/approval?repository=acme%2Fapi&amp;number=42"');
    expect(html).toContain(en.pullRequests.card.humanApproval);
  });

  /**
   * An organization admin edits and deletes a share an agent posted, which no person authored.
   */
  test("shows Edit and Delete to an admin on an agent's share", () => {
    const html = renderCard({ ...share, authorId: "u-agent", authorKind: "AGENT" }, "u-admin");
    expect(html).toContain('href="/pull-requests/s1/edit"');
    expect(html).toContain(`>${en.pullRequests.card.delete}<`);
  });

  /**
   * An organization admin does not edit or delete a share another person posted.
   */
  test("hides Edit and Delete from an admin on another person's share", () => {
    const html = renderCard(share, "u-admin");
    expect(html).not.toContain('href="/pull-requests/s1/edit"');
    expect(html).not.toContain(`>${en.pullRequests.card.delete}<`);
  });
});
