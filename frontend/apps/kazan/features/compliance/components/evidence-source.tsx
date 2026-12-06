"use client";

import { useTranslations } from "next-intl";
import { ExternalLink } from "lucide-react";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { NO_VALUE } from "../lib/display";
import { isSafeHttpUrl } from "../lib/evidence-source";
import { EvidenceType, type Evidence } from "../schemas";

const LINK_CLASS =
  "text-primary inline-flex items-center gap-1 text-xs underline-offset-2 hover:underline";

/**
 * Where an evidence item's proof lives: a pull request, a ticket, a backup
 * run or its files. A pull request link opens only when it is an http(s)
 * URL; any other value shows as plain text.
 */
export function EvidenceSource({ evidence }: { evidence: Evidence }) {
  const t = useTranslations("compliance.evidence");

  switch (evidence.type) {
    case EvidenceType.PULL_REQUEST: {
      const pullRequest = evidence.pullRequest;
      if (!pullRequest) return <span className="text-muted-foreground">{NO_VALUE}</span>;
      return isSafeHttpUrl(pullRequest.url) ? (
        <a href={pullRequest.url} target="_blank" rel="noopener noreferrer" className={LINK_CLASS}>
          <span className="truncate">{pullRequest.title}</span>
          <ExternalLink className="size-3 shrink-0" aria-hidden />
        </a>
      ) : (
        <span className="text-xs">{pullRequest.title}</span>
      );
    }
    case EvidenceType.TICKET:
      if (!evidence.ticket) return <span className="text-muted-foreground">{NO_VALUE}</span>;
      return (
        <Link
          href={`/ticket/${encodeURIComponent(evidence.ticket.key)}`}
          className={LINK_CLASS}
          title={evidence.ticket.title}
        >
          <span className="font-mono">{evidence.ticket.key}</span>
        </Link>
      );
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
