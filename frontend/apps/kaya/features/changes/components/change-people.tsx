import { useTranslations } from "next-intl";

import { PackLink, UserLink } from "@/components/common";
import type { Owner } from "@/features/scope/schemas";

import type { ChangeResponse } from "../schemas";
import { approvalState, personReference, type PeopleLookup } from "./change-data";

/** A grey bar where a name will be, so a reader never sees a wrong word while names load. */
function NamePlaceholder({ label }: { label: string }) {
  return (
    <span className="bg-muted inline-block h-4 w-24 animate-pulse rounded align-middle">
      <span className="sr-only">{label}</span>
    </span>
  );
}

/** A proposer or reviewer by name, linked to their sessions, or to their runs for an agent. */
export function ChangePerson({
  userId,
  people,
  className,
}: {
  userId: string;
  people: PeopleLookup;
  className?: string;
}) {
  const t = useTranslations("changes");
  const person = personReference(t, userId, people);
  if (person.kind === "loading") return <NamePlaceholder label={t("people.loading")} />;
  return <UserLink userId={userId} name={person.name} agent={person.agent} className={className} />;
}

/** The pack of a change, linked to the packs page; a pack deleted since reads as such, unlinked. */
export function ChangePack({
  packId,
  owners,
  ownersFailed,
  className,
}: {
  packId: string;
  /** Every pack; undefined while they load or after the read failed. */
  owners: readonly Owner[] | undefined;
  ownersFailed: boolean;
  className?: string;
}) {
  const t = useTranslations("changes");
  if (owners === undefined) {
    if (!ownersFailed) return <NamePlaceholder label={t("people.loadingPack")} />;
    return <PackLink packId={packId} name={null} className={className} />;
  }
  const owner = owners.find((entry: Owner) => entry.id === packId);
  if (!owner) return <span className="text-muted-foreground">{t("list.deletedPack")}</span>;
  return <PackLink packId={packId} name={owner.name} className={className} />;
}

/** Where a change stands on approval, in words, with the approver linked. */
export function ApprovalText({
  change,
  people,
}: {
  change: Pick<ChangeResponse, "version" | "requiredRole" | "reviews">;
  people: PeopleLookup;
}) {
  const t = useTranslations("changes");
  const state = approvalState(change);
  switch (state.kind) {
    case "notSubmitted":
      return <span className="text-muted-foreground">{t("approval.notSubmitted")}</span>;
    case "needs":
      return <>{t(state.role === "OWNER" ? "approval.needsOwner" : "approval.needsAdmin")}</>;
    case "approvedBy":
      return (
        <>
          {t.rich("approval.approvedBy", {
            who: () => <ChangePerson userId={state.reviewerId} people={people} />,
          })}
        </>
      );
    case "imported":
      return <span className="text-muted-foreground">{t("approval.imported")}</span>;
    case "approved":
      return <>{t("approval.approved")}</>;
    case "rejected":
      return <>{t("approval.rejected")}</>;
  }
}
