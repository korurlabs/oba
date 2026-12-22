"use client";

import { useTranslations } from "next-intl";
import { Badge } from "@oba/ui/sky/badge";
import type { TicketExpirationType } from "../schemas";

/**
 * What runs out, as a labelled outline chip, so the Expirations list reads at
 * a glance which rows are certificates, domains or contracts. Neutral ink: the
 * kind is information; the Expires column carries the urgency.
 */
export function ExpirationTypeBadge({ expirationType }: { expirationType: TicketExpirationType }) {
  const t = useTranslations("ticket.expiration.types");
  return (
    <Badge variant="outline" className="font-medium whitespace-nowrap">
      {t(expirationType)}
    </Badge>
  );
}
