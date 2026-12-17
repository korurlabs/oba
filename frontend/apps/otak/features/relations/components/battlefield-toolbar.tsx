"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import { AlertTriangle } from "lucide-react";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Badge } from "@oba/ui/sky/badge";
import { NativeSelect } from "@oba/ui/sky/field";
import { memberName } from "@/features/members/lib/member-options";
import { useOutreaches } from "@/features/outreaches/hooks/use-outreaches";
import { OutreachStatus } from "@/features/outreaches/schemas";
import { NO_OWNER } from "../lib/battlefield-overview";
import type { RelationOwner, RelationOwnerCandidate } from "../schemas";

/** One draft is enough to know the total: the server counts every draft in the page's pagination. */
const DRAFT_COUNT_QUERY = { status: OutreachStatus.DRAFT, page: 1, amount: 1 };

interface BattlefieldOwnerSelectProps {
  /** The owner the battlefield is narrowed to, `NO_OWNER`, or null for everyone. */
  value: string | null;
  candidates: readonly RelationOwnerCandidate[] | undefined;
  /** Owners of relations on the battlefield; one who left the members list can still be picked. */
  owners: readonly RelationOwner[];
  isLoading: boolean;
  isError: boolean;
  onChange: (owner: string | null) => void;
}

/**
 * Narrows the battlefield to one salesperson's deals, to the deals nobody
 * owns, or shows everyone's. While the members load the select waits; when
 * they fail it says so and still offers the owners the battlefield knows.
 */
export function BattlefieldOwnerSelect({
  value,
  candidates,
  owners,
  isLoading,
  isError,
  onChange,
}: BattlefieldOwnerSelectProps) {
  const t = useTranslations("relations");
  const options = useMemo(() => {
    const listed = (candidates ?? []).map((candidate) => ({
      value: candidate.userId,
      label: memberName(candidate),
    }));
    for (const owner of owners) {
      if (!listed.some((option) => option.value === owner.id)) {
        listed.push({ value: owner.id, label: owner.name });
      }
    }
    return listed;
  }, [candidates, owners]);

  return (
    <span className="flex items-center gap-2">
      {isError && (
        <span className="text-warning-text flex items-center gap-1 text-sm" role="status">
          <AlertTriangle className="size-4 shrink-0" aria-hidden="true" />
          {t("filters.ownersLoadError")}
        </span>
      )}
      <NativeSelect
        aria-label={t("filters.ownerLabel")}
        aria-busy={isLoading}
        disabled={isLoading}
        value={value ?? ""}
        onChange={(event) => onChange(event.target.value === "" ? null : event.target.value)}
        className="w-44"
      >
        <option value="">{t("battlefield.owner.everyone")}</option>
        <option value={NO_OWNER}>{t("noOwner")}</option>
        {options.map((option) => (
          <option key={option.value} value={option.value}>
            {option.label}
          </option>
        ))}
      </NativeSelect>
    </span>
  );
}

/**
 * How many outreaches wait as drafts, linked to that list, so drafts are
 * sent before they go stale. Hidden when there are none; a failed count is
 * shown in the warning colour instead of hiding the chip, so nobody reads
 * the silence as "no drafts".
 */
export function BattlefieldDraftsChip() {
  const t = useTranslations("relations");
  const drafts = useOutreaches(DRAFT_COUNT_QUERY);

  if (drafts.isError) {
    return (
      <span className="text-warning-text flex items-center gap-1 text-sm" role="status">
        <AlertTriangle className="size-4 shrink-0" aria-hidden="true" />
        {t("battlefield.draftsError")}
      </span>
    );
  }
  if (drafts.data === undefined) {
    return <span className="bg-muted h-6 w-40 animate-pulse rounded-md" aria-hidden="true" />;
  }
  const count = drafts.data.pagination?.totalElements ?? 0;
  if (count === 0) return null;
  return (
    <Badge asChild variant="warning" className="h-6">
      <Link href={{ pathname: "/outreaches", query: { status: OutreachStatus.DRAFT } }}>
        {t("battlefield.drafts", { count })}
      </Link>
    </Badge>
  );
}
