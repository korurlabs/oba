"use client";

import { useTranslations } from "next-intl";
import { MessageSquare } from "lucide-react";
import { useTicketComments } from "../hooks/use-tickets";

/** Id of the comments section in the ticket dialog, which the header's count scrolls to. */
export const TICKET_COMMENTS_SECTION_ID = "ticket-comments";

interface TicketCommentsJumpProps {
  boardId: string;
  ticketId: string;
}

/**
 * The number of comments in the ticket dialog's header, a button that scrolls
 * to them: the section sits below the attachments, out of view when the dialog
 * opens. Hidden while there is nothing to jump to; a failed load is reported
 * by the comments section itself.
 */
export function TicketCommentsJump({ boardId, ticketId }: TicketCommentsJumpProps) {
  const t = useTranslations("ticket.comments");
  const { data } = useTicketComments(boardId, ticketId);
  const count = data?.data?.length ?? 0;
  if (count === 0) return null;

  const label = t("jump", { count });
  return (
    <button
      type="button"
      onClick={() => document.getElementById(TICKET_COMMENTS_SECTION_ID)?.scrollIntoView()}
      aria-label={label}
      title={label}
      className="text-muted-foreground hover:bg-muted hover:text-foreground focus-visible:ring-primary flex shrink-0 items-center gap-1 rounded px-1.5 py-0.5 text-xs focus-visible:ring-2 focus-visible:outline-none"
    >
      <MessageSquare className="h-3.5 w-3.5" aria-hidden="true" />
      {count}
    </button>
  );
}
