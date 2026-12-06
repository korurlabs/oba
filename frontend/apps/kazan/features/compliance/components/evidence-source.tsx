"use client";

import { useTranslations } from "next-intl";
import { ExternalLink } from "lucide-react";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { useDateFormat } from "@oba/shared/libs/i18n/use-date-format";
import { PULL_REQUESTS_PATH } from "@/features/chat/lib/chat-route";
import { NO_VALUE } from "../lib/display";
import { githubPullRequestUrl, joinSourceParts, pullRequestLabel } from "../lib/evidence-source";
import { EvidenceType, type Evidence } from "../schemas";

const LINK_CLASS =
  "text-primary inline-flex min-w-0 items-center gap-1 text-xs underline-offset-2 hover:underline";

function NoSource() {
  return <span className="text-muted-foreground">{NO_VALUE}</span>;
}

/**
 * The pull request as "owner/name #123 Title". It opens on GitHub when the
 * repository and number are known, else in the app's pull request channel.
 */
function PullRequestSource({ evidence }: { evidence: Evidence }) {
  const label = pullRequestLabel(
    evidence.pullRequestRepository,
    evidence.pullRequestNumber,
    evidence.pullRequestTitle
  );
  if (!label) return <NoSource />;
  const url = githubPullRequestUrl(evidence.pullRequestRepository, evidence.pullRequestNumber);
  if (url) {
    return (
      <a href={url} target="_blank" rel="noopener noreferrer" className={LINK_CLASS} title={label}>
        <span className="truncate">{label}</span>
        <ExternalLink className="size-3 shrink-0" aria-hidden />
      </a>
    );
  }
  if (evidence.pullRequestId) {
    return (
      <Link href={PULL_REQUESTS_PATH} className={LINK_CLASS} title={label}>
        <span className="truncate">{label}</span>
      </Link>
    );
  }
  return <span className="text-xs">{label}</span>;
}

/** The ticket as "OPS-42 Title", opening the ticket's page by its key. */
function TicketSource({ evidence }: { evidence: Evidence }) {
  const label = joinSourceParts([evidence.ticketKey, evidence.ticketTitle]);
  if (!label) return <NoSource />;
  if (!evidence.ticketKey) return <span className="text-xs">{label}</span>;
  return (
    <Link
      href={`/ticket/${encodeURIComponent(evidence.ticketKey)}`}
      className={LINK_CLASS}
      title={label}
    >
      <span className="truncate">{label}</span>
    </Link>
  );
}

/** The backup run as its name at the provider and the time it completed. */
function BackupRunSource({ evidence }: { evidence: Evidence }) {
  const { formatDateTime } = useDateFormat();
  const completedAt = evidence.backupRunCompletedAt
    ? formatDateTime(evidence.backupRunCompletedAt)
    : null;
  const label = joinSourceParts([evidence.backupRunName, completedAt]);
  if (!label) return <NoSource />;
  return (
    <Link href="/backup-runs" className={LINK_CLASS} title={label}>
      <span className="truncate">{label}</span>
    </Link>
  );
}

/** Where an evidence item's proof lives: a pull request, a ticket, a backup run or its files. */
export function EvidenceSource({ evidence }: { evidence: Evidence }) {
  const t = useTranslations("compliance.evidence");

  switch (evidence.type) {
    case EvidenceType.PULL_REQUEST:
      return <PullRequestSource evidence={evidence} />;
    case EvidenceType.TICKET:
      return <TicketSource evidence={evidence} />;
    case EvidenceType.BACKUP_RUN:
      return <BackupRunSource evidence={evidence} />;
    case EvidenceType.FILE:
      return <span className="text-xs">{t("source.files")}</span>;
  }
}
