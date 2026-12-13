"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Separator } from "@/components/ui/separator";
import { Skeleton } from "@/components/ui/skeleton";
import { useAllTickets } from "@/features/all-tickets/hooks/use-all-tickets";
import { RegisterLoadError } from "@/features/compliance/components/register-load-error";
import { TicketStatusIcon } from "@/features/tickets/components/ticket-status-icon";
import { ticketKeyPath } from "@/features/tickets/lib/ticket-route-params";

/**
 * The tickets that fix a vulnerability, read from the cross-board ticket list
 * filtered by it, so the remediation work is traceable from the vulnerability.
 * The list holds the tickets on the reader's boards, sub-tickets included.
 * The link is set on the ticket, so this section only shows it.
 */
export function RemediationTicketsSection({ vulnerabilityId }: { vulnerabilityId: string }) {
  const t = useTranslations("vulnerabilities.remediation");
  const params = useMemo(() => ({ vulnerabilityId }), [vulnerabilityId]);
  const query = useAllTickets(params);
  const tickets = query.data?.data ?? [];

  return (
    <section className="flex flex-col gap-2">
      <Separator />
      <h3 className="text-sm font-semibold">{t("title")}</h3>
      {query.isPending ? (
        <div className="flex flex-col gap-2" aria-busy="true">
          <Skeleton className="h-6 w-full" />
          <Skeleton className="h-6 w-2/3" />
        </div>
      ) : query.isError ? (
        <RegisterLoadError isRetrying={query.isFetching} onRetry={() => void query.refetch()} />
      ) : tickets.length === 0 ? (
        <p className="text-muted-foreground text-sm">{t("empty")}</p>
      ) : (
        <ul className="divide-border flex flex-col divide-y">
          {tickets.map((ticket) => (
            <li key={ticket.id} className="flex items-center gap-3 py-2">
              <Link
                href={ticketKeyPath(ticket.key)}
                className="text-primary font-mono text-xs font-semibold underline-offset-2 hover:underline"
              >
                {ticket.key}
              </Link>
              <span className="text-foreground min-w-0 flex-1 truncate text-sm">{ticket.title}</span>
              <TicketStatusIcon status={ticket.status} size={14} />
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
