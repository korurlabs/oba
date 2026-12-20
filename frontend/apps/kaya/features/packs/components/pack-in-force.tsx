"use client";

import Link from "next/link";
import type { ReactNode } from "react";
import { useTranslations } from "next-intl";

import { RelativeTime, UserLink } from "@/components/common";
import { useMembers } from "@/features/members/hooks/use-members";
import { useVersion } from "@/features/versions/hooks/use-versions";
import { memberName } from "@/lib/identity/member-name";
import { useNow } from "@/lib/use-now";

/**
 * The version of a pack that its repositories receive now, linked to its
 * change, with who proposed it and when it was approved; a pack without an
 * approved version says so. A failed read shows only the version link, since
 * the versions table below repeats the facts.
 */
export function PackInForce({ currentVersionId }: { currentVersionId: string | null }) {
  const t = useTranslations("packs.detail");
  const tMember = useTranslations("memberName");
  const now = useNow(60_000);
  const version = useVersion(currentVersionId ?? "");
  const members = useMembers();
  const names = new Map(
    (members.data?.data ?? []).map((member) => [member.userId, member.displayName])
  );
  if (currentVersionId === null) {
    return <p className="text-muted-foreground text-sm">{t("noVersionInForce")}</p>;
  }
  const detail = version.data?.data;
  const link = (chunks: ReactNode) => (
    <Link
      href={`/changes/${encodeURIComponent(currentVersionId)}`}
      className="text-foreground font-medium hover:underline"
    >
      {chunks}
    </Link>
  );
  if (!detail?.decidedAt) {
    return (
      <p className="text-muted-foreground text-sm">
        {t.rich("inForceShort", { version: link, number: detail?.number ?? "" })}
      </p>
    );
  }
  const decidedAt = detail.decidedAt;
  return (
    <p className="text-muted-foreground text-sm">
      {t.rich("inForce", {
        number: detail.number,
        version: link,
        proposer: () => (
          <UserLink
            userId={detail.proposedBy}
            name={memberName(tMember, detail.proposedBy, names)}
            className="text-foreground"
          />
        ),
        when: () => <RelativeTime value={decidedAt} now={now} />,
      })}
    </p>
  );
}
