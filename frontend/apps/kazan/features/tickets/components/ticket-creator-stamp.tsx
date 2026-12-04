"use client";

import { useTranslations } from "next-intl";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { UserAvatar } from "@/components/ui/user-avatar";
import { cn } from "@/lib/utils";
import type {
  TicketCreatedByResponse,
  TicketCreatedBySystemActorResponse,
} from "../schemas";
import { SystemActorBadge } from "./system-actor-badge";

interface TicketCreatorStampProps {
  createdAt: string;
  createdBy?: TicketCreatedByResponse | null;
  createdBySystemActor?: TicketCreatedBySystemActorResponse | null;
  className?: string;
}

/**
 * Who created a ticket and when: the creator (a user, or a system actor such
 * as an integration) followed by the creation date and time. Hidden on narrow
 * screens, where the ticket header has no room beside its chips.
 */
export function TicketCreatorStamp({
  createdAt,
  createdBy,
  createdBySystemActor,
  className,
}: TicketCreatorStampProps) {
  const t = useTranslations("ticket.table");
  const { formatDateTime } = useDateFormat();

  let creator: React.ReactNode = null;
  if (createdBySystemActor) {
    creator = <SystemActorBadge actor={createdBySystemActor} />;
  } else if (createdBy) {
    creator = (
      <UserAvatar user={createdBy} size="xs" nameClassName="text-muted-foreground text-xs" />
    );
  }

  return (
    <div
      className={cn("hidden min-w-0 items-center gap-2 md:flex", className)}
      title={t("createdBy")}
    >
      <span className="sr-only">{t("createdBy")}</span>
      {creator}
      <time dateTime={createdAt} className="text-muted-foreground text-xs whitespace-nowrap">
        {formatDateTime(createdAt)}
      </time>
    </div>
  );
}
