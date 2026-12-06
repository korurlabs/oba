"use client";

import { useTranslations } from "next-intl";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { PULL_REQUESTS_PATH } from "@/features/chat/lib/chat-route";
import { NO_VALUE } from "../lib/display";
import { EvidenceType, type Evidence } from "../schemas";

const LINK_CLASS =
  "text-primary inline-flex items-center gap-1 text-xs underline-offset-2 hover:underline";

/**
 * Where an evidence item's proof lives: a pull request, a ticket, a backup
 * run or its files. The server sends only the id of the source, so a pull
 * request and a backup run link to their own pages in the app; a ticket is
 * named by its kind.
 */
export function EvidenceSource({ evidence }: { evidence: Evidence }) {
  const t = useTranslations("compliance.evidence");

  switch (evidence.type) {
    case EvidenceType.PULL_REQUEST:
      if (!evidence.pullRequestId) return <span className="text-muted-foreground">{NO_VALUE}</span>;
      return (
        <Link href={PULL_REQUESTS_PATH} className={LINK_CLASS}>
          {t("source.pullRequest")}
        </Link>
      );
    case EvidenceType.TICKET:
      if (!evidence.ticketId) return <span className="text-muted-foreground">{NO_VALUE}</span>;
      return <span className="text-xs">{t("source.ticket")}</span>;
    case EvidenceType.BACKUP_RUN:
      return (
        <Link href="/backup-runs" className={LINK_CLASS}>
          {t("source.backupRun")}
        </Link>
      );
    case EvidenceType.FILE:
      return <span className="text-xs">{t("source.files")}</span>;
  }
}
