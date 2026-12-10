"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useTranslations } from "next-intl";
import type { ReactNode } from "react";
import { ArrowLeft } from "lucide-react";

import { Badge } from "@oba/ui/sky/badge";
import { Button } from "@oba/ui/sky/button";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { ConfirmDialog } from "@/components/ui/confirm-dialog";
import { LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { ReasonDialog } from "@/components/reason-dialog";
import { RebaseDialog } from "@/features/versions/components/change-control";
import { ChangeLockTip, useOpenChange } from "@/features/versions/components/open-change";
import { ownerById } from "@/features/scope/components/owners";
import { scopeOfOwner, scopeValue } from "@/features/scope/components/scope-data";
import { usePackEffective } from "@/features/scope/hooks/use-effective";
import { useOwners } from "@/features/scope/hooks/use-owners";
import type { EffectiveItemResponse, Owner } from "@/features/scope/schemas";
import { useMembers } from "@/features/members/hooks/use-members";
import { describeError } from "@/lib/api/error-text";
import { ERROR_CODES, KayaApiError } from "@/lib/api/errors";
import { dateTimeText } from "@/lib/format-time";
import { useIdentity } from "@/lib/identity/identity-context";
import { memberName } from "@/lib/identity/member-name";

import { useChange, useSubmitDraft } from "../hooks/use-changes";
import { useDeleteDraft, useRestoreVersion } from "@/features/versions/hooks/use-versions";
import type { ChangeDetailResponse, ChangeTranslator, ReviewResponse } from "../schemas";
import {
  STATUS_VARIANTS,
  approverText,
  changeTitle,
  draftViolationsTitle,
  versionOwnerLabel,
  mayRestore,
  reviewActions,
} from "./change-data";
import { DiffView } from "./diff-view";
import { CommentForm, ReviewButtons } from "./review-controls";
import { Violations } from "./violations";

function Meta({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex flex-col gap-0.5">
      <dt className="text-muted-foreground text-xs">{label}</dt>
      <dd className="text-sm">{children}</dd>
    </div>
  );
}

function Reviews({
  reviews,
  memberNames,
}: {
  reviews: readonly ReviewResponse[];
  memberNames: ReadonlyMap<string, string>;
}) {
  const t = useTranslations("changes");
  const tMember = useTranslations("memberName");
  const tTime = useTranslations("time");
  if (reviews.length === 0) {
    return <p className="text-muted-foreground text-sm">{t("detail.noReviews")}</p>;
  }
  return (
    <ol className="flex flex-col gap-3">
      {reviews.map((review: ReviewResponse) => (
        <li key={review.id} className="flex flex-col gap-1 rounded-md border p-3">
          <div className="flex flex-wrap items-center gap-2 text-sm">
            <span className="font-medium">
              {memberName(tMember, review.reviewerId, memberNames)}
            </span>
            <span>{t(`decision.${review.decision}`)}</span>
            <span className="text-muted-foreground text-xs">
              {dateTimeText(tTime, review.createdAt)}
            </span>
          </div>
          {review.comment && (
            <p className="text-sm break-words whitespace-pre-wrap">{review.comment}</p>
          )}
        </li>
      ))}
    </ol>
  );
}

/** An override whose base the change moves to a newer version of the parent's item. */
export type OverrideBaseMove = { path: string; packName: string; from: number; to: number };

/**
 * The overrides whose base differs between a change and the version it is
 * based on. A Keep moves only the base and changes no file, so without these
 * lines the reviewer would see a change with nothing in it.
 */
export function overrideBaseMoves(
  t: ChangeTranslator,
  changed: readonly EffectiveItemResponse[],
  base: readonly EffectiveItemResponse[],
  owners: readonly Owner[] | undefined
): OverrideBaseMove[] {
  const before = new Map(
    base
      .filter((item: EffectiveItemResponse) => item.own && item.override?.baseVersionId)
      .map((item: EffectiveItemResponse) => [item.path, item.override] as const)
  );
  const moves: OverrideBaseMove[] = [];
  for (const item of changed) {
    const after = item.override;
    const previous = before.get(item.path);
    if (!item.own || !after?.baseVersionId || !previous?.baseVersionId) continue;
    if (after.baseVersionId === previous.baseVersionId) continue;
    if (after.baseItemVersion == null || previous.baseItemVersion == null) continue;
    const pack = owners?.find((owner: Owner) => owner.id === after.basePackId);
    moves.push({
      path: item.path,
      packName: pack?.name ?? t("detail.parentPack"),
      from: previous.baseItemVersion,
      to: after.baseItemVersion,
    });
  }
  return moves;
}

/** The override bases a change moves, listed above its file diffs. */
function OverrideBaseMoves({
  packId,
  versionId,
  baseVersionId,
  owners,
}: {
  packId: string;
  versionId: string;
  baseVersionId: string;
  owners: readonly Owner[] | undefined;
}) {
  const t = useTranslations("changes");
  const tApi = useTranslations("apiErrors");
  const changed = usePackEffective(packId, versionId);
  const base = usePackEffective(packId, baseVersionId);
  const error = changed.error ?? base.error;
  if (error !== null) {
    return (
      <LoadError
        title={t("detail.overridesLoadError")}
        message={describeError(tApi, error)}
        onRetry={() => {
          void changed.refetch();
          void base.refetch();
        }}
      />
    );
  }
  const moves = overrideBaseMoves(t, changed.data?.data ?? [], base.data?.data ?? [], owners);
  if (moves.length === 0) return null;
  return (
    <ul className="flex flex-col gap-2" aria-label={t("detail.overrideBases")}>
      {moves.map((move: OverrideBaseMove) => (
        <li key={move.path} className="flex flex-col gap-0.5 rounded-md border p-3">
          <span className="text-sm font-medium">
            {t("detail.overrideBaseMove", { from: move.from, to: move.to })}
          </span>
          <span className="text-muted-foreground text-xs">
            {t.rich("detail.overrideBaseSource", {
              path: move.path,
              pack: move.packName,
              mono: (chunks) => <span className="font-mono">{chunks}</span>,
            })}
          </span>
        </li>
      ))}
    </ul>
  );
}

/**
 * Rebase, submit, delete and continue the viewer's own open change. Continue
 * editing makes it the open change, so it waits while another change is open:
 * only one change collects edits at a time.
 */
function DraftActions({
  change,
  lockedBy,
}: {
  change: ChangeDetailResponse;
  lockedBy: string | null;
}) {
  const t = useTranslations("changes");
  const router = useRouter();
  const submit = useSubmitDraft();
  const remove = useDeleteDraft();
  const { setChangeId } = useOpenChange();
  const { version } = change;
  const reviewed = version.decidedAt != null || change.reviews.length > 0;
  return (
    <div className="flex flex-wrap items-start gap-3">
      <span className="flex items-center gap-1">
        <Button
          size="sm"
          variant="outline"
          disabled={lockedBy !== null}
          onClick={() => {
            setChangeId(version.id);
            router.push(
              `/rules?scope=${encodeURIComponent(scopeValue(scopeOfOwner({ id: version.packId })))}`
            );
          }}
        >
          {t("detail.continueEditing")}
        </Button>
        {lockedBy !== null && <ChangeLockTip packName={lockedBy} />}
      </span>
      <ReasonDialog
        trigger={<Button size="sm">{t("detail.submitForReview")}</Button>}
        title={t("detail.submitTitle")}
        description={
          <p>{t("detail.submitDescription", { approver: approverText(t, change.requiredRole) })}</p>
        }
        confirmLabel={t("detail.submit")}
        onConfirm={(reason: string) =>
          submit.mutateAsync({ draftId: version.id, data: { reason } })
        }
      />
      <RebaseDialog draftId={version.id} />
      {!reviewed && (
        <ConfirmDialog
          trigger={
            <Button size="sm" variant="outline">
              {t("detail.deleteChange")}
            </Button>
          }
          title={t("detail.deleteTitle")}
          description={<p>{t("detail.deleteDescription")}</p>}
          confirmLabel={t("detail.delete")}
          destructive
          onConfirm={async () => {
            await remove.mutateAsync(version.id);
            router.push("/changes");
          }}
        />
      )}
    </div>
  );
}

/**
 * One change: what it is, its diff against its base, the rules it breaks
 * now, its reviews, and what the viewer may do. The server's permissions
 * decide; a refused control is greyed out with the reason.
 */
export function ChangeDetail({ versionId }: { versionId: string }) {
  const t = useTranslations("changes");
  const tScope = useTranslations("scope");
  const tApi = useTranslations("apiErrors");
  const tMember = useTranslations("memberName");
  const tTime = useTranslations("time");
  const identity = useIdentity();
  const router = useRouter();
  const change = useChange(versionId);
  const members = useMembers();
  const { owners } = useOwners();
  const restore = useRestoreVersion();
  const openChange = useOpenChange().change;
  const detail = change.data?.data;
  const memberNames = new Map(
    (members.data?.data ?? []).map((member) => [member.userId, member.displayName])
  );

  if (change.error !== null && detail === undefined) {
    const gone =
      change.error instanceof KayaApiError && change.error.code === ERROR_CODES.NOT_FOUND;
    return (
      <div className="flex flex-col gap-4">
        <BackLink />
        <LoadError
          title={gone ? t("detail.notFound") : t("detail.loadError")}
          message={describeError(tApi, change.error)}
          onRetry={() => void change.refetch()}
        />
      </div>
    );
  }
  if (!detail) return <TableLoading label={t("detail.loading")} />;

  const { version } = detail;
  const actions = reviewActions(t, detail, identity);
  const owner = owners?.find((entry: Owner) => entry.id === version.packId);
  const currentVersionId = owners ? (owner?.currentVersionId ?? null) : undefined;
  const ownerText = versionOwnerLabel(t, tScope, version, owners);
  const ownDraft = version.status === "DRAFT" && version.proposedBy === identity.me.id;
  const violations = detail.violations ?? [];
  const openPackName = (packId: string): string =>
    (owners && ownerById(owners, packId)?.name) ?? t("detail.anotherPack");
  const continueLockedBy =
    openChange !== null && openChange.id !== version.id ? openPackName(openChange.packId) : null;
  const restoreLockedBy =
    openChange !== null && openChange.packId !== version.packId
      ? openPackName(openChange.packId)
      : null;

  return (
    <div className="flex flex-col gap-6">
      <PageHeading
        title={changeTitle(t, tScope, version, owners)}
        back={{ href: "/changes", label: t("detail.allChanges") }}
        description={
          <div className="mt-1 flex flex-col gap-2">
            <div className="flex flex-wrap items-center gap-2">
              <Badge variant={STATUS_VARIANTS[version.status]}>
                {t(`status.${version.status}`)}
              </Badge>
              {version.executableChange && <Badge variant="warning">{t("executable")}</Badge>}
              {version.id === currentVersionId && (
                <Badge variant="info">{t("detail.current")}</Badge>
              )}
            </div>
            <dl className="grid grid-cols-2 gap-x-6 gap-y-2 sm:grid-cols-4">
              <Meta label={t("detail.of")}>{ownerText}</Meta>
              <Meta label={t("detail.source")}>{t(`source.${version.source}`)}</Meta>
              <Meta label={t("detail.proposedBy")}>
                {memberName(tMember, version.proposedBy, memberNames)}
              </Meta>
              <Meta label={t("detail.approvalBy")}>{approverText(t, detail.requiredRole)}</Meta>
              <Meta label={t("detail.created")}>{dateTimeText(tTime, version.createdAt)}</Meta>
              <Meta label={t("detail.submitted")}>
                {version.submittedAt
                  ? dateTimeText(tTime, version.submittedAt)
                  : t("detail.notYet")}
              </Meta>
              {version.decidedAt && (
                <Meta label={t("detail.decided")}>{dateTimeText(tTime, version.decidedAt)}</Meta>
              )}
            </dl>
            {version.reason && (
              <p className="max-w-3xl text-sm break-words whitespace-pre-wrap">{version.reason}</p>
            )}
          </div>
        }
      />

      <div className="flex flex-wrap items-start gap-3">
        <ReviewButtons
          versionId={version.id}
          approve={actions.approve}
          reject={actions.reject}
          approveDescription={t("detail.approveDescription", {
            number: version.number,
            owner: ownerText,
          })}
        />
        {ownDraft && <DraftActions change={detail} lockedBy={continueLockedBy} />}
        {mayRestore(version, currentVersionId) && (
          <span className="flex items-center gap-1">
            <ConfirmDialog
              trigger={
                <Button size="sm" variant="outline" disabled={restoreLockedBy !== null}>
                  {t("detail.restore")}
                </Button>
              }
              title={t("detail.restoreTitle", { number: version.number })}
              description={<p>{t("detail.restoreDescription", { number: version.number })}</p>}
              confirmLabel={t("detail.restore")}
              onConfirm={async () => {
                const created = await restore.mutateAsync(version.id);
                const id = created.data?.id;
                if (!id) throw new Error(t("detail.restoreUnnamed"));
                router.push(`/changes/${encodeURIComponent(id)}`);
              }}
            />
            {restoreLockedBy !== null && <ChangeLockTip packName={restoreLockedBy} />}
          </span>
        )}
      </div>

      {(version.status === "IN_REVIEW" || ownDraft) && violations.length > 0 && (
        <Violations
          violations={violations}
          title={ownDraft ? draftViolationsTitle(t, violations.length) : undefined}
        />
      )}

      <section className="flex flex-col gap-3" aria-labelledby="diff-title">
        <h2 id="diff-title">{t("detail.files")}</h2>
        {version.baseVersionId && (
          <OverrideBaseMoves
            packId={version.packId}
            versionId={version.id}
            baseVersionId={version.baseVersionId}
            owners={owners}
          />
        )}
        <DiffView versionId={version.id} base={version.baseVersionId ? "version" : "empty"} />
      </section>

      <section className="flex flex-col gap-3" aria-labelledby="reviews-title">
        <h2 id="reviews-title">{t("detail.reviews")}</h2>
        <Reviews reviews={detail.reviews} memberNames={memberNames} />
        <CommentForm versionId={version.id} state={actions.comment} />
      </section>
    </div>
  );
}

function BackLink() {
  const t = useTranslations("changes");
  return (
    <Link
      href="/changes"
      className="text-muted-foreground hover:text-foreground flex w-fit items-center gap-1 text-sm"
    >
      <ArrowLeft className="size-4" aria-hidden />
      {t("detail.allChanges")}
    </Link>
  );
}
