import type { ReactNode } from "react";
import { appUrl } from "@oba/shared/constants/apps";

interface ChatTicketKeyLinkProps {
  /** The ticket's key; the link points at its full page in Kazan, `/ticket/<KEY>`. */
  ticketKey: string;
  /** The ticket's title, on hover. */
  title?: string;
  className?: string;
  children: ReactNode;
}

/**
 * A link from a message to a ticket. Tickets live in Kazan, so the link opens
 * the ticket's page there in a new tab and the reader keeps their place in
 * the conversation. The Kazan origin comes with the run-time config, so it is
 * read while rendering.
 */
export function ChatTicketKeyLink({ ticketKey, title, className, children }: ChatTicketKeyLinkProps) {
  return (
    <a
      href={`${appUrl("kazan")}/ticket/${encodeURIComponent(ticketKey)}`}
      target="_blank"
      rel="noopener noreferrer"
      title={title}
      className={className}
    >
      {children}
    </a>
  );
}
