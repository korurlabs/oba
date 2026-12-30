import type { VersionStatus } from "@/features/versions/schemas";
import { SkillsApiError } from "@/lib/api/errors";
import type { Identity } from "@/lib/identity/identity-context";

import type { ChangeFilterParams } from "../hooks/use-change-filter-params";
import { CHANGES_PAGE_SIZE } from "../hooks/use-changes";
import { ownerLabel } from "@/features/scope/components/owner-labels";
import type { ScopeTranslator } from "@/features/scope/components/scope-source";
import type { Owner } from "@/features/scope/schemas";
import {
  rebaseConflictSchema,
  type FileDiffResponse,
  type RebaseConflict,
  type VersionResponse,
} from "@/features/versions/schemas";
import {
  type ChangeDetailResponse,
  type ChangeQueryRequest,
  type ChangeResponse,
  type ChangeTranslator,
  type ReviewResponse,
} from "../schemas";

type BadgeVariant = "muted" | "warning" | "success" | "error" | "info" | "secondary";

/**
 * The badge colour of each version status; its words are `changes.status.<STATUS>`.
 * A SUPERSEDED version reads as approved earlier, since it was, and keeps a
 * quieter colour so the version that replaced it stands out.
 */
export const STATUS_VARIANTS: Readonly<Record<VersionStatus, BadgeVariant>> = {
  DRAFT: "muted",
  IN_REVIEW: "warning",
  APPROVED: "success",
  REJECTED: "error",
  SUPERSEDED: "secondary",
};

/**
 * The statuses offered as a filter. REJECTED is never set, since a rejection
 * reopens the change. SUPERSEDED keeps an option of its own, worded as its
 * rows read, because the list filters by one status and the approved option
 * returns only the current versions.
 */
export const STATUS_FILTERS: readonly VersionStatus[] = [
  "IN_REVIEW",
  "DRAFT",
  "APPROVED",
  "SUPERSEDED",
];

/** The URL filters as the list request; an unknown page falls back to the first. */
export function toChangeQuery(filters: ChangeFilterParams): ChangeQueryRequest {
  const query: ChangeQueryRequest = {
    page: Math.max(1, filters.page),
    amount: CHANGES_PAGE_SIZE,
  };
  if (filters.status !== null) query.status = filters.status;
  if (filters.packId !== null && filters.packId !== "") query.packId = filters.packId;
  return query;
}

/** The label of the pack a version belongs to; packs load separately, so it may be unknown. */
export function versionOwnerLabel(
  t: ChangeTranslator,
  tScope: ScopeTranslator,
  version: Pick<VersionResponse, "packId">,
  owners: readonly Owner[] | undefined
): string {
  const owner = owners?.find((entry: Owner) => entry.id === version.packId);
  if (owner) return ownerLabel(tScope, owner);
  return owners === undefined ? t("data.unknownPack") : t("data.gonePack");
}

/** "Version 7 of Pack village" as a change's title. */
export function changeTitle(
  t: ChangeTranslator,
  tScope: ScopeTranslator,
  version: Pick<VersionResponse, "number" | "packId">,
  owners: readonly Owner[] | undefined
): string {
  return t("data.title", {
    number: version.number,
    owner: versionOwnerLabel(t, tScope, version, owners),
  });
}

/** Who approves it: an owner for executable code, hooks or permissions; else an admin. */
export function approverText(t: ChangeTranslator, requiredRole: string): string {
  return requiredRole === "OWNER" ? t("data.approverOwner") : t("data.approverAdmin");
}

/**
 * The member and agent names a change page resolves user ids with. The
 * platform's member list leaves agents out, and lists agents to an ADMIN or
 * OWNER only, so a user found in neither list is a former member only when the
 * agents could be read.
 */
export type PeopleLookup = {
  /** False until every list the viewer may read has answered or failed. */
  ready: boolean;
  /** A list failed, so a missing user may simply be unread. */
  failed: boolean;
  /** The agent list was read, so a user missing from both lists is no agent. */
  agentsKnown: boolean;
  members: ReadonlyMap<string, string>;
  agents: ReadonlyMap<string, string>;
};

/**
 * How a user reference shows: nothing yet while the names load, so no wrong
 * word flashes up; else the name and whether it is an agent. A null name
 * shows the link's own "Unknown user".
 */
export type PersonReference =
  { kind: "loading" } | { kind: "known"; name: string | null; agent: boolean };

/**
 * `name` is the one the API sent with the id, so it shows at once. The lists
 * then only tell whether the user is an agent, whose link opens its runs;
 * until they answer, the link opens the person's sessions. Without a sent
 * name the user no longer exists or the answer named nobody, and the lists
 * decide the word.
 */
export function personReference(
  t: ChangeTranslator,
  userId: string,
  people: PeopleLookup,
  name?: string | null
): PersonReference {
  const sent = name?.trim();
  if (sent) return { kind: "known", name: sent, agent: people.agents.has(userId) };
  if (!people.ready) return { kind: "loading" };
  const member = people.members.get(userId);
  if (member !== undefined) return { kind: "known", name: member, agent: false };
  const agent = people.agents.get(userId);
  if (agent !== undefined) return { kind: "known", name: agent, agent: true };
  if (people.failed) return { kind: "known", name: null, agent: false };
  return {
    kind: "known",
    name: people.agentsKnown ? t("people.formerMember") : t("people.agentOrFormerMember"),
    agent: false,
  };
}

/**
 * Where a change stands on approval. Only a change in review waits for
 * someone, so only then the required role shows; an approved or superseded
 * one names who approved it, as the version records it, else from its
 * APPROVE review. A seed version is approved on import without a review.
 */
export type ApprovalState =
  | { kind: "notSubmitted" }
  | { kind: "needs"; role: "OWNER" | "ADMIN" }
  | { kind: "approvedBy"; reviewerId: string; name: string | null }
  | { kind: "imported" }
  | { kind: "approved" }
  | { kind: "rejected" };

export function approvalState(
  change: Pick<ChangeResponse, "version" | "requiredRole" | "reviews">
): ApprovalState {
  const { status, source, approvedBy, approvedByName } = change.version;
  if (status === "DRAFT") return { kind: "notSubmitted" };
  if (status === "IN_REVIEW") {
    return { kind: "needs", role: change.requiredRole === "OWNER" ? "OWNER" : "ADMIN" };
  }
  if (status === "REJECTED") return { kind: "rejected" };
  if (approvedBy) {
    return { kind: "approvedBy", reviewerId: approvedBy, name: approvedByName ?? null };
  }
  // Reviews come oldest first, so the last approval is the one that counts.
  let approval: ReviewResponse | null = null;
  for (const review of change.reviews) {
    if (review.decision === "APPROVE") approval = review;
  }
  if (approval !== null) {
    return {
      kind: "approvedBy",
      reviewerId: approval.reviewerId,
      name: approval.reviewerName ?? null,
    };
  }
  return source === "SEED" ? { kind: "imported" } : { kind: "approved" };
}

/**
 * The moment that matters for a change in the list. The update time is not
 * it: approving a version saves the one it replaces as superseded, which
 * moves that older version's update time to now.
 */
export type ChangeMoment = { kind: "submitted" | "approved" | "decided" | "edited"; at: string };

export function changeMoment(
  version: Pick<VersionResponse, "status" | "submittedAt" | "decidedAt" | "updatedAt" | "createdAt">
): ChangeMoment {
  if (version.status === "IN_REVIEW") {
    return { kind: "submitted", at: version.submittedAt ?? version.createdAt };
  }
  if (version.status === "APPROVED" || version.status === "SUPERSEDED") {
    return { kind: "approved", at: version.decidedAt ?? version.createdAt };
  }
  if (version.status === "REJECTED") {
    return { kind: "decided", at: version.decidedAt ?? version.createdAt };
  }
  return { kind: "edited", at: version.updatedAt ?? version.createdAt };
}

/** A review control: not shown, usable, or shown greyed out with the reason. */
export type ActionState =
  { kind: "hidden" } | { kind: "enabled" } | { kind: "disabled"; reason: string };

export type ReviewActions = {
  approve: ActionState;
  reject: ActionState;
  comment: ActionState;
};

const HIDDEN: ActionState = { kind: "hidden" };
const ENABLED: ActionState = { kind: "enabled" };

/**
 * What the viewer may do on a change. The server's `canApprove` and
 * `canReview` decide; this only explains a refusal. A member below ADMIN
 * sees no review control, and nothing is reviewed outside IN_REVIEW.
 */
export function reviewActions(
  t: ChangeTranslator,
  detail: Pick<
    ChangeDetailResponse,
    "version" | "requiredRole" | "violations" | "canApprove" | "canReview"
  >,
  identity: Pick<Identity, "can"> & { me: { id: string } }
): ReviewActions {
  if (detail.version.status !== "IN_REVIEW" || !identity.can("ADMIN")) {
    return { approve: HIDDEN, reject: HIDDEN, comment: HIDDEN };
  }
  const proposer = detail.version.proposedBy === identity.me.id;
  const ownProposal = t("data.ownProposal");
  const review: ActionState = detail.canReview
    ? ENABLED
    : { kind: "disabled", reason: proposer ? ownProposal : t("data.cannotReview") };

  let approve: ActionState = ENABLED;
  if (!detail.canApprove) {
    const violations = detail.violations ?? [];
    let reason = t("data.cannotApprove");
    if (proposer) reason = ownProposal;
    else if (detail.requiredRole === "OWNER" && !identity.can("OWNER")) {
      reason = t("data.ownerApproves");
    } else if (violations.length > 0) {
      reason = t("data.breaksRules");
    }
    approve = { kind: "disabled", reason };
  }
  return { approve, reject: review, comment: review };
}

/**
 * The heading over the rules the viewer's own open change breaks: the server
 * checks an open change only for its proposer, as a submit would, so the heading
 * says the submit is refused until they are fixed.
 */
export function draftViolationsTitle(t: ChangeTranslator, count: number): string {
  return t("data.draftViolations", { count });
}

/**
 * Whether a version can be restored: it was released (approved or
 * superseded) and is not its owner's current version, which would change
 * nothing. While the current version is unknown, only a superseded one is
 * offered, since an approved one is usually current.
 */
export function mayRestore(
  version: Pick<VersionResponse, "id" | "status">,
  currentVersionId: string | null | undefined
): boolean {
  if (version.status === "SUPERSEDED") return version.id !== currentVersionId;
  if (version.status === "APPROVED") {
    return currentVersionId !== undefined && version.id !== currentVersionId;
  }
  return false;
}

/** The conflicts of a refused rebase or submit (409 SKL_CFG_002); null for any other error. */
export function rebaseConflictsOf(error: unknown): RebaseConflict[] | null {
  if (!(error instanceof SkillsApiError) || error.code !== "SKL_CFG_002") return null;
  const raw = error.errorValues.conflicts;
  if (!Array.isArray(raw)) return [];
  return raw.flatMap((entry: unknown) => {
    const parsed = rebaseConflictSchema.safeParse(entry);
    return parsed.success ? [parsed.data] : [];
  });
}

// ── Diff ────────────────────────────────────────────────────────────

export type DiffLineKind = "header" | "hunk" | "added" | "removed" | "context" | "note";

export type DiffLine = { kind: DiffLineKind; text: string };

/** The lines of a git-format unified diff, each with what it is for colouring. */
export function diffLines(unifiedDiff: string): DiffLine[] {
  const lines = unifiedDiff.split("\n");
  if (lines.at(-1) === "") lines.pop();
  return lines.map((text: string): DiffLine => {
    if (text.startsWith("--- ") || text.startsWith("+++ ")) return { kind: "header", text };
    if (text.startsWith("@@")) return { kind: "hunk", text };
    if (text.startsWith("+")) return { kind: "added", text };
    if (text.startsWith("-")) return { kind: "removed", text };
    if (text.startsWith("\\")) return { kind: "note", text };
    return { kind: "context", text };
  });
}

/** Counts of added and removed lines, for a file's heading. */
export function diffStats(unifiedDiff: string | null | undefined): {
  added: number;
  removed: number;
} {
  if (!unifiedDiff) return { added: 0, removed: 0 };
  return diffLines(unifiedDiff).reduce(
    (stats, line: DiffLine) => ({
      added: stats.added + (line.kind === "added" ? 1 : 0),
      removed: stats.removed + (line.kind === "removed" ? 1 : 0),
    }),
    { added: 0, removed: 0 }
  );
}

/**
 * What a diff entry shows besides its lines: a mode change, a symlink and its
 * target, or binary content. Empty when the line diff says it all.
 */
export function diffNotes(t: ChangeTranslator, file: FileDiffResponse): string[] {
  const notes: string[] = [];
  if (file.change === "MODIFIED" && file.oldMode && file.newMode && file.oldMode !== file.newMode) {
    notes.push(t("data.modeChanged", { from: file.oldMode, to: file.newMode }));
  }
  if (
    file.oldSymlinkTarget &&
    file.newSymlinkTarget &&
    file.oldSymlinkTarget !== file.newSymlinkTarget
  ) {
    notes.push(
      t("data.symlinkRetargeted", { from: file.oldSymlinkTarget, to: file.newSymlinkTarget })
    );
  } else if (file.newSymlinkTarget && file.newSymlinkTarget !== file.oldSymlinkTarget) {
    notes.push(t("data.symlinkAdded", { target: file.newSymlinkTarget }));
  } else if (file.oldSymlinkTarget && file.change === "DELETED") {
    notes.push(t("data.symlinkRemoved", { target: file.oldSymlinkTarget }));
  }
  if (file.binary) notes.push(t("data.binary"));
  if (file.unifiedDiff === "" && notes.length === 0) notes.push(t("data.modeOnly"));
  return notes;
}
