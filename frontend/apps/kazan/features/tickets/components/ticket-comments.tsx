"use client";

import { useTranslations } from "next-intl";
import { AlertCircle, MessageSquare } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { InlineAlert } from "@/components/ui/inline-alert";
import { Skeleton } from "@/components/ui/skeleton";
import { chatUserName } from "@/features/chat/lib/chat-direct";
import {
  renderChatMarkdown,
  type ChatMarkdownContext,
} from "@/features/chat/lib/render-chat-markdown";
import { useTicketComments } from "../hooks/use-tickets";

interface TicketCommentsProps {
  boardId: string;
  ticketId: string;
}

/**
 * A ticket's comments, read-only, in the order the server returns them
 * (oldest first). Agents write most of them, often with a markdown link to
 * the run that needs a person, so the text renders as chat markdown with
 * clickable links. The page holds no member list, so a mention shows as an
 * unknown member and a ticket key stays text.
 */
export function TicketComments({ boardId, ticketId }: TicketCommentsProps) {
  const t = useTranslations("ticket.comments");
  const tMessage = useTranslations("chat.message");
  const { formatDateTime } = useDateFormat();
  const { data, isPending, isError } = useTicketComments(boardId, ticketId);

  if (isPending) return <Skeleton className="h-24 w-full" />;
  if (isError) {
    return <InlineAlert variant="danger" icon={<AlertCircle />} description={t("loadError")} />;
  }

  const comments = data.data ?? [];
  if (comments.length === 0) {
    return (
      <div className="flex flex-col items-center justify-center rounded-lg border border-dashed p-6 text-center">
        <MessageSquare className="text-muted-foreground h-8 w-8" />
        <p className="text-muted-foreground mt-2 text-sm">{t("empty")}</p>
      </div>
    );
  }

  const markdown: ChatMarkdownContext = {
    users: {},
    ticketRefs: [],
    linkedTickets: [],
    meId: undefined,
    mentionsMe: false,
    labels: { unknownMember: tMessage("unknownMember"), unknownTicket: tMessage("unknownTicket") },
  };

  return (
    <ol className="space-y-4">
      {comments.map((comment) => (
        <li key={comment.id} className="border-border border-b pb-4 last:border-b-0">
          <div className="flex min-w-0 items-baseline gap-2">
            <span className="text-foreground truncate text-sm font-semibold">
              {chatUserName({
                firstName: comment.authorFirstName,
                lastName: comment.authorLastName,
                email: comment.authorEmail,
              }) || markdown.labels.unknownMember}
            </span>
            <time
              dateTime={comment.createdAt}
              className="text-muted-foreground text-xs whitespace-nowrap"
            >
              {formatDateTime(comment.createdAt)}
            </time>
          </div>
          <div className="text-foreground mt-1 min-w-0 space-y-1 text-sm leading-relaxed">
            {renderChatMarkdown(comment.content, markdown)}
          </div>
        </li>
      ))}
    </ol>
  );
}
