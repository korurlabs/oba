"use client";

import type { ReactNode } from "react";
import { useNow, useTranslations } from "next-intl";
import { AlertCircle } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { InlineAlert } from "@/components/ui/inline-alert";
import { Skeleton } from "@/components/ui/skeleton";
import { useTicketExpirationReminders } from "../hooks/use-tickets";
import type { TicketExpirationResponse } from "../schemas";
import { PanelSection } from "./ticket-panel-section";
import { TicketKeyLink } from "./ticket-key-link";

const LINK_CLASS = "text-primary text-xs font-medium hover:underline";
const HEADING_CLASS = "text-muted-foreground text-xs font-medium";
const ROW_CLASS = "flex min-w-0 flex-wrap items-baseline gap-x-2 text-xs";

interface TicketExpirationRemindersProps {
  boardId: string;
  ticketId: string;
  expiration: TicketExpirationResponse;
}

function LinkRow({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex min-w-0 items-baseline gap-2 text-xs">
      <span className="text-muted-foreground w-28 shrink-0">{label}</span>
      {children}
    </div>
  );
}

function fullName(firstName: string | null, lastName: string | null): string {
  return [firstName, lastName].filter(Boolean).join(" ");
}

/**
 * Who was reminded of an EXPIRATION ticket and who is reminded next, so a
 * renewal is never missed without anyone noticing. Sent lists every email,
 * also those about an earlier expiry; Planned is what the server would send
 * now, so it follows an assignee or expiry change at once. Also links the
 * ticket a renewal came from and the one it opened.
 */
export function TicketExpirationReminders({
  boardId,
  ticketId,
  expiration,
}: TicketExpirationRemindersProps) {
  const t = useTranslations("ticket.expiration.reminders");
  const tExpiration = useTranslations("ticket.expiration");
  const { formatDate, formatDateTime } = useDateFormat();
  const now = useNow();
  const { data, isPending, isError } = useTicketExpirationReminders(boardId, ticketId);

  const stepLabel = (leadDays: number) =>
    leadDays > 0 ? t("daysBefore", { days: leadDays }) : t("atExpiry");

  const links = (expiration.previousTicketKey || expiration.nextTicketKey) && (
    <div className="col-span-full flex flex-col gap-1.5">
      {expiration.previousTicketKey && (
        <LinkRow label={tExpiration("previousTicket")}>
          <TicketKeyLink ticketKey={expiration.previousTicketKey} className={LINK_CLASS}>
            {expiration.previousTicketKey}
          </TicketKeyLink>
        </LinkRow>
      )}
      {expiration.nextTicketKey && (
        <LinkRow label={tExpiration("nextTicket")}>
          <TicketKeyLink ticketKey={expiration.nextTicketKey} className={LINK_CLASS}>
            {expiration.nextTicketKey}
          </TicketKeyLink>
        </LinkRow>
      )}
    </div>
  );

  let body: ReactNode;
  if (isPending) {
    body = <Skeleton className="col-span-full h-16 w-full" />;
  } else if (isError) {
    body = (
      <div className="col-span-full">
        <InlineAlert variant="danger" icon={<AlertCircle />} description={t("loadError")} />
      </div>
    );
  } else {
    const sent = data.data?.sent ?? [];
    const planned = data.data?.planned ?? [];
    body = (
      <>
        <div className="col-span-full flex flex-col gap-1.5">
          <h4 className={HEADING_CLASS}>{t("sent")}</h4>
          {sent.length === 0 ? (
            <p className="text-muted-foreground text-xs">{t("noneSent")}</p>
          ) : (
            <ul className="flex flex-col gap-1">
              {sent.map((reminder) => (
                <li
                  key={`${reminder.recipientId}-${reminder.expiresAt}-${reminder.leadDays}`}
                  className={ROW_CLASS}
                >
                  <span className="text-foreground font-medium">
                    {fullName(reminder.recipientFirstName, reminder.recipientLastName) ||
                      t("unknownPerson")}
                  </span>
                  <span className="text-muted-foreground">{stepLabel(reminder.leadDays)}</span>
                  <span className="text-muted-foreground">
                    {t("expiryOf", { date: formatDate(reminder.expiresAt) })}
                  </span>
                  <time dateTime={reminder.sentAt} className="text-muted-foreground">
                    {formatDateTime(reminder.sentAt)}
                  </time>
                </li>
              ))}
            </ul>
          )}
        </div>
        <div className="col-span-full flex flex-col gap-1.5">
          <h4 className={HEADING_CLASS}>{t("planned")}</h4>
          {planned.length === 0 ? (
            <p className="text-muted-foreground text-xs">{t("nonePlanned")}</p>
          ) : (
            <ul className="flex flex-col gap-1">
              {planned.map((step) => (
                <li key={step.leadDays} className={ROW_CLASS}>
                  <span className="text-foreground font-medium">{stepLabel(step.leadDays)}</span>
                  <time dateTime={step.dueAt} className="text-muted-foreground">
                    {new Date(step.dueAt).getTime() <= now.getTime()
                      ? t("nextRun")
                      : formatDate(step.dueAt)}
                  </time>
                  <span className="text-muted-foreground">
                    {step.recipients
                      .map(
                        (recipient) =>
                          fullName(recipient.firstName, recipient.lastName) || t("unknownPerson"),
                      )
                      .join(", ")}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </div>
      </>
    );
  }

  return (
    <PanelSection title={t("section")}>
      {links}
      {body}
    </PanelSection>
  );
}
