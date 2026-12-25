import { describe, expect, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import type { ApiResponse } from "@oba/shared/schema";
import en from "@/locales/en.json";
import { TICKET_KEYS } from "../hooks/query-keys";
import type { TicketCommentResponse } from "../schemas";
import { TicketCommentsJump } from "./ticket-comments-jump";

const BOARD_ID = "b1";
const TICKET_ID = "t1";

function comment(id: string): TicketCommentResponse {
  return {
    id,
    createdAt: "2026-12-01T09:00:00Z",
    updatedAt: "2026-12-01T09:00:00Z",
    content: "Looks good.",
    authorId: "u-person",
    authorEmail: "ada@example.com",
    authorFirstName: "Ada",
    authorLastName: "Lovelace",
  };
}

/** Renders the count over a query cache that holds the comments, or none while they still load. */
function render(comments: TicketCommentResponse[] | null): string {
  const queryClient = new QueryClient();
  if (comments) {
    queryClient.setQueryData<ApiResponse<TicketCommentResponse[]>>(
      TICKET_KEYS.comments(BOARD_ID, TICKET_ID),
      { success: true, message: "", data: comments }
    );
  }
  return renderToStaticMarkup(
    <QueryClientProvider client={queryClient}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <TicketCommentsJump boardId={BOARD_ID} ticketId={TICKET_ID} />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
}

describe("TicketCommentsJump", () => {
  test.each([
    [1, "Go to 1 comment"],
    [2, "Go to 2 comments"],
  ])("shows a count of %d on a button named for what it does", (count, name) => {
    const html = render(Array.from({ length: count }, (_, index) => comment(`c${index}`)));
    expect(html).toStartWith('<button type="button"');
    expect(html).toContain(`aria-label="${name}"`);
    expect(html).toContain(`</svg>${count}</button>`);
  });

  test("shows nothing for a ticket without comments, nor while they load", () => {
    expect(render([])).toBe("");
    expect(render(null)).toBe("");
  });
});
