"use client";

import Link from "next/link";
import type { ReactNode } from "react";
import { useTranslations } from "next-intl";

import { MemberLink, RelativeTime } from "@/components/common";
import type { Owner } from "@/features/scope/schemas";
import { useVersion } from "@/features/versions/hooks/use-versions";
import { useNow } from "@/lib/use-now";

/**
 * The version of a pack that its repositories receive now, linked to its
 * change, with who proposed it and when it was approved: the pack's last
 * change. A pack without an approved version says so. The version's number
 * comes from its read, so a plain line holds its place while the read runs
 * or after it failed; the versions table below repeats the facts and offers
 * its own retry. The pack list names the proposer, which the version's read
 * does not; a list entry for another version is out of date and is ignored.
 */
export function PackInForce({
  currentVersionId,
  listed,
}: {
  currentVersionId: string | null;
  /** The pack as the pack list gave it; undefined when the list does not hold it. */
  listed?: Owner;
}) {
  const t = useTranslations("packs.detail");
  const now = useNow(60_000);
  const version = useVersion(currentVersionId ?? "");
  if (currentVersionId === null) {
    return <p className="text-muted-foreground text-sm">{t("noVersionInForce")}</p>;
  }
  const detail = version.data?.data;
  if (!detail) {
    const loading = version.data === undefined && version.error === null;
    return (
      <p className="text-muted-foreground text-sm">
        {loading ? t("inForceLoading") : t("inForceLoadError")}
      </p>
    );
  }
  const link = (chunks: ReactNode) => (
    <Link
      href={`/changes/${encodeURIComponent(currentVersionId)}`}
      className="text-foreground font-medium hover:underline"
    >
      {chunks}
    </Link>
  );
  if (!detail.decidedAt) {
    return (
      <p className="text-muted-foreground text-sm">
        {t.rich("inForceShort", { version: link, number: detail.number })}
      </p>
    );
  }
  const decidedAt = detail.decidedAt;
  const lastChange = listed?.currentVersionId === currentVersionId ? listed : undefined;
  const proposedBy = lastChange?.lastChangedBy ?? detail.proposedBy;
  const proposerName = lastChange?.lastChangedBy ? lastChange.lastChangedByName : null;
  return (
    <p className="text-muted-foreground text-sm">
      {t.rich("inForce", {
        number: detail.number,
        version: link,
        proposer: () => (
          <MemberLink userId={proposedBy} name={proposerName} className="text-foreground" />
        ),
        when: () => <RelativeTime value={lastChange?.lastChangedAt ?? decidedAt} now={now} />,
      })}
    </p>
  );
}
