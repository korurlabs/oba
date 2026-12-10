import { describe, expect, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import type { ApiResponse } from "@oba/shared/schema";
import en from "@/locales/en.json";
import { TICKET_KEYS } from "../hooks/query-keys";
import type { TicketCommentResponse } from "../schemas";
import { TicketComments } from "./ticket-comments";

// The comments come from the query cache as the GET put them there; the hook, the component and the messages are real.
const BOARD_ID = "b1";
const TICKET_ID = "t1";

function comment(overrides: Partial<TicketCommentResponse>): TicketCommentResponse {
  return {
    id: "c1",
    createdAt: "2026-12-01T09:00:00Z",
    updatedAt: "2026-12-01T09:00:00Z",
    content: "Looks good.",
    authorId: "u-person",
    authorEmail: "ada@example.com",
    authorFirstName: "Ada",
    authorLastName: "Lovelace",
    ...overrides,
  };
}

function render(comments: TicketCommentResponse[]): string {
  const queryClient = new QueryClient();
  queryClient.setQueryData<ApiResponse<TicketCommentResponse[]>>(
    TICKET_KEYS.comments(BOARD_ID, TICKET_ID),
    {
      success: true,
      message: "",
      data: comments,
    }
  );
  return renderToStaticMarkup(
    <QueryClientProvider client={queryClient}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <TicketComments boardId={BOARD_ID} ticketId={TICKET_ID} />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
}

describe("TicketComments", () => {
  /** An agent author has a first name and no last name: the name shows alone, without "null" or a trailing space. */
  test("names an agent author by its first name when its last name is null", () => {
    const html = render([
      comment({
        authorId: "u-agent",
        authorFirstName: "Builder",
        authorLastName: null,
        authorEmail: null,
      }),
    ]);

    expect(html).toContain(">Builder</span>");
    expect(html).not.toContain("null");
  });

  /** A markdown link in a comment becomes an anchor to its URL that opens in a new tab, not literal markdown. */
  test("renders a markdown link as a clickable anchor", () => {
    const html = render([
      comment({ content: "Waiting for a decision: [open the run](https://example.com/runs/r1)" }),
    ]);

    expect(html).toContain(
      '<a href="https://example.com/runs/r1" target="_blank" rel="noopener noreferrer"'
    );
    expect(html).toContain(">open the run</a>");
    expect(html).not.toContain("](https://");
  });

  /** The comments render in the order of the response, which the server sends oldest first. */
  test("shows the comments in the given order", () => {
    const html = render([
      comment({ id: "c1", createdAt: "2026-12-01T09:00:00Z", content: "First comment" }),
      comment({ id: "c2", createdAt: "2026-12-02T09:00:00Z", content: "Second comment" }),
    ]);

    expect(html.indexOf("First comment")).toBeGreaterThan(-1);
    expect(html.indexOf("First comment")).toBeLessThan(html.indexOf("Second comment"));
  });

  /** A ticket without comments shows the empty-state text instead of an empty list. */
  test("shows the empty state when the ticket has no comments", () => {
    const html = render([]);

    expect(html).toContain(en.ticket.comments.empty);
    expect(html).not.toContain("<ol");
  });
});
