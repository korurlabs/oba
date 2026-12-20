"use client";

import Link from "next/link";
import type { ReactNode } from "react";
import { useTranslations } from "next-intl";

import { RelativeTime, UserLink } from "@/components/common";
import { useGuardedLink } from "@/features/versions/components/draft-context";
import { memberName } from "@/lib/identity/member-name";
import { useNow } from "@/lib/use-now";

import type { LastChange } from "./version-menu-data";

/**
 * Who last changed a file and when, under its heading: the version that put
 * the text in force, linked to its change, the proposer, the approver when a
 * review approved it, and how long ago. A governance admin asks this first,
 * so it does not wait behind the History tab.
 */
export function LastChangeLine({
  change,
  memberNames,
}: {
  change: LastChange;
  memberNames: ReadonlyMap<string, string>;
}) {
  const t = useTranslations("editor.lastChange");
  const tMember = useTranslations("memberName");
  const guard = useGuardedLink();
  const now = useNow(60_000);
  const { entry, approverId } = change;
  const person = (userId: string) => (
    <UserLink
      userId={userId}
      name={memberName(tMember, userId, memberNames)}
      className="text-foreground"
    />
  );
  const values = {
    number: entry.number,
    version: (chunks: ReactNode) => (
      <Link
        href={`/changes/${encodeURIComponent(entry.versionId)}`}
        onClick={guard}
        className="text-foreground hover:underline"
      >
        {chunks}
      </Link>
    ),
    proposer: () => person(entry.proposedBy),
    approver: () => (approverId === null ? null : person(approverId)),
    when: () => <RelativeTime value={change.decidedAt} now={now} />,
  };
  return (
    <p className="text-muted-foreground text-xs">
      {approverId === null ? t.rich("withoutApprover", values) : t.rich("withApprover", values)}
    </p>
  );
}
