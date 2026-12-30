import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import { SkillsApiError } from "@/lib/api/errors";
import { hasRole, type OrganizationRole } from "@/lib/identity/schemas";
import en from "@/locales/en.json";

import type { ChangeDetailResponse } from "../schemas";
import type { FileDiffResponse } from "@/features/versions/schemas";
import {
  approvalState,
  changeMoment,
  diffLines,
  diffNotes,
  diffStats,
  mayRestore,
  personReference,
  rebaseConflictsOf,
  reviewActions,
  STATUS_FILTERS,
  toChangeQuery,
  type PeopleLookup,
} from "./change-data";

// The real English messages, so each reason and note is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "changes" });

type Detail = Parameters<typeof reviewActions>[1];

function detail(
  overrides: Partial<Omit<Detail, "version">> & { status?: string; proposedBy?: string } = {}
): Detail {
  const { status = "IN_REVIEW", proposedBy = "user-ada", ...rest } = overrides;
  return {
    version: { status, proposedBy } as ChangeDetailResponse["version"],
    requiredRole: "ADMIN",
    violations: [],
    canApprove: true,
    canReview: true,
    ...rest,
  };
}

function viewer(role: OrganizationRole, id = "user-me") {
  return { me: { id }, can: (required: OrganizationRole) => hasRole(role, required) };
}

describe("reviewActions", () => {
  /** reviewActions hides all three review controls from a member. */
  test("a member sees no review control", () => {
    expect(reviewActions(t, detail(), viewer("MEMBER"))).toEqual({
      approve: { kind: "hidden" },
      reject: { kind: "hidden" },
      comment: { kind: "hidden" },
    });
  });

  /** reviewActions hides the controls of a change that is not in review, even from an owner. */
  test("nothing is reviewed outside IN_REVIEW", () => {
    const actions = reviewActions(t, detail({ status: "APPROVED" }), viewer("OWNER"));
    expect(actions.approve.kind).toBe("hidden");
    expect(actions.comment.kind).toBe("hidden");
  });

  /** reviewActions enables Approve, Reject and Comment for an admin the server lets review. */
  test("an eligible admin approves, rejects and comments", () => {
    const actions = reviewActions(t, detail(), viewer("ADMIN"));
    expect(actions.approve.kind).toBe("enabled");
    expect(actions.reject.kind).toBe("enabled");
    expect(actions.comment.kind).toBe("enabled");
  });

  /** reviewActions greys out all three controls for the proposer and gives the proposer rule. */
  test("the proposer's controls are greyed out with the proposer rule", () => {
    const actions = reviewActions(
      t,
      detail({ proposedBy: "user-me", canApprove: false, canReview: false }),
      viewer("OWNER")
    );
    expect(actions.approve).toEqual({
      kind: "disabled",
      reason: "You proposed this change, so another admin or owner reviews it.",
    });
    expect(actions.reject.kind).toBe("disabled");
    expect(actions.comment.kind).toBe("disabled");
  });

  /** reviewActions keeps executable code for an owner to approve; an admin may still reject it. */
  test("an admin may not approve executable code but may reject it", () => {
    const actions = reviewActions(
      t,
      detail({ requiredRole: "OWNER", canApprove: false, canReview: true }),
      viewer("ADMIN")
    );
    expect(actions.approve.kind).toBe("disabled");
    expect(actions.approve.kind === "disabled" && actions.approve.reason).toContain(
      "only an owner approves it"
    );
    expect(actions.reject.kind).toBe("enabled");
  });

  /** reviewActions greys out Approve of a change that breaks the rules and says so. */
  test("a change that breaks rules cannot be approved now", () => {
    const actions = reviewActions(
      t,
      detail({ canApprove: false, violations: [{ path: "a", rule: "FILE_TOO_LARGE" }] }),
      viewer("OWNER")
    );
    expect(actions.approve.kind === "disabled" && actions.approve.reason).toContain(
      "breaks the rules"
    );
  });

  /** reviewActions follows the server for an owner's own rollback: Approve on, Reject off. */
  test("an owner approving their own rollback follows the server", () => {
    const actions = reviewActions(
      t,
      detail({ proposedBy: "user-me", requiredRole: "OWNER", canApprove: true, canReview: false }),
      viewer("OWNER")
    );
    expect(actions.approve.kind).toBe("enabled");
    expect(actions.reject.kind).toBe("disabled");
  });
});

describe("mayRestore", () => {
  test("a released version other than the current one", () => {
    expect(mayRestore({ id: "v-1", status: "SUPERSEDED" }, "v-2")).toBe(true);
    expect(mayRestore({ id: "v-2", status: "APPROVED" }, "v-2")).toBe(false);
    expect(mayRestore({ id: "v-2", status: "APPROVED" }, "v-3")).toBe(true);
  });

  test("never a draft or a version in review", () => {
    expect(mayRestore({ id: "v-1", status: "DRAFT" }, "v-2")).toBe(false);
    expect(mayRestore({ id: "v-1", status: "IN_REVIEW" }, "v-2")).toBe(false);
  });

  test("while the current version is unknown, only a superseded one", () => {
    expect(mayRestore({ id: "v-1", status: "SUPERSEDED" }, undefined)).toBe(true);
    expect(mayRestore({ id: "v-1", status: "APPROVED" }, undefined)).toBe(false);
  });
});

describe("rebaseConflictsOf", () => {
  test("reads the conflicts of SKL_CFG_002 and skips malformed entries", () => {
    const error = new SkillsApiError("x", 409, "SKL_CFG_002", {
      currentVersionId: "v-9",
      conflicts: [
        { path: "AGENTS.md", draftChange: "MODIFIED", currentChange: "DELETED" },
        { draftChange: "MODIFIED" },
      ],
    });
    expect(rebaseConflictsOf(error)).toEqual([
      { path: "AGENTS.md", draftChange: "MODIFIED", currentChange: "DELETED" },
    ]);
  });

  test("an empty list for a stale base without conflicts, null for another error", () => {
    expect(rebaseConflictsOf(new SkillsApiError("x", 409, "SKL_CFG_002", {}))).toEqual([]);
    expect(rebaseConflictsOf(new SkillsApiError("x", 409, "SKL_CFG_015"))).toBeNull();
    expect(rebaseConflictsOf(new Error("boom"))).toBeNull();
  });
});

describe("toChangeQuery", () => {
  test("sends only the filters that are set, from page 1", () => {
    expect(toChangeQuery({ status: null, packId: null, page: 0 })).toEqual({
      page: 1,
      amount: 25,
    });
    expect(toChangeQuery({ status: "IN_REVIEW", packId: "p-1", page: 3 })).toEqual({
      page: 3,
      amount: 25,
      status: "IN_REVIEW",
      packId: "p-1",
    });
    expect(toChangeQuery({ status: null, packId: "", page: 1 })).toEqual({
      page: 1,
      amount: 25,
    });
    expect(toChangeQuery({ status: null, packId: "k-1", page: 1 })).toEqual({
      page: 1,
      amount: 25,
      packId: "k-1",
    });
  });
});

describe("STATUS_FILTERS", () => {
  /**
   * The list filters by one status, so an earlier approved version keeps an option of its own,
   * worded as its rows read, and no option says superseded.
   */
  test("offers each status by distinct words, earlier approved ones apart", () => {
    const labels = STATUS_FILTERS.map((status) => t(`status.${status}`));
    expect(labels).toEqual(["In review", "Draft", "Approved", "Approved earlier"]);
    expect(labels.join(" ")).not.toMatch(/superseded/i);
  });
});

const DIFF =
  "--- a/AGENTS.md\n+++ b/AGENTS.md\n@@ -1,2 +1,2 @@\n # Title\n-old\n+new\n+more\n\\ No newline at end of file\n";

const ENTRY: FileDiffResponse = {
  path: "AGENTS.md",
  change: "MODIFIED",
  oldMode: "FILE",
  newMode: "FILE",
  oldSha256: "a",
  newSha256: "b",
  oldSymlinkTarget: null,
  newSymlinkTarget: null,
  binary: false,
  unifiedDiff: DIFF,
};

describe("diff helpers", () => {
  test("classifies each line of a unified diff", () => {
    expect(diffLines(DIFF).map((line) => line.kind)).toEqual([
      "header",
      "header",
      "hunk",
      "context",
      "removed",
      "added",
      "added",
      "note",
    ]);
  });

  test("counts added and removed lines, not the headers", () => {
    expect(diffStats(DIFF)).toEqual({ added: 2, removed: 1 });
    expect(diffStats(null)).toEqual({ added: 0, removed: 0 });
  });

  /** diffNotes names a mode change, a symlink target and binary content, and nothing else. */
  test("notes a mode change, a symlink, binary content", () => {
    expect(diffNotes(t, ENTRY)).toEqual([]);
    expect(diffNotes(t, { ...ENTRY, newMode: "EXECUTABLE", unifiedDiff: "" })).toEqual([
      "Changed from a file to an executable.",
    ]);
    expect(
      diffNotes(t, {
        ...ENTRY,
        change: "ADDED",
        oldMode: null,
        newMode: "SYMLINK",
        newSymlinkTarget: "AGENTS.md",
        unifiedDiff: null,
      })
    ).toEqual(["A symlink to AGENTS.md."]);
    expect(diffNotes(t, { ...ENTRY, binary: true, unifiedDiff: null })).toEqual([
      "Binary content; no line diff is shown.",
    ]);
  });
});

describe("personReference", () => {
  const people: PeopleLookup = {
    ready: true,
    failed: false,
    agentsKnown: true,
    members: new Map([["u-ada", "Ada"]]),
    agents: new Map([["u-bot", "build-agent"]]),
  };

  /** No word shows while names load, so a member is never called former for a moment. */
  test("shows nothing while the names load", () => {
    expect(personReference(t, "u-ada", { ...people, ready: false })).toEqual({ kind: "loading" });
  });

  test("a member reads by name and an agent by name, marked as an agent", () => {
    expect(personReference(t, "u-ada", people)).toEqual({
      kind: "known",
      name: "Ada",
      agent: false,
    });
    expect(personReference(t, "u-bot", people)).toEqual({
      kind: "known",
      name: "build-agent",
      agent: true,
    });
  });

  /**
   * A name the API sent shows at once, even before the lists answer; the agent
   * list still marks an agent, and a blank name counts as none.
   */
  test("a sent name shows at once, and the agent list marks an agent", () => {
    expect(personReference(t, "u-new", { ...people, ready: false }, "Ada Lovelace")).toEqual({
      kind: "known",
      name: "Ada Lovelace",
      agent: false,
    });
    expect(personReference(t, "u-bot", people, "build-agent")).toEqual({
      kind: "known",
      name: "build-agent",
      agent: true,
    });
    expect(personReference(t, "u-ada", { ...people, ready: false }, " ")).toEqual({
      kind: "loading",
    });
  });

  /** A user in neither list is former only when the agents were read; a failed read names nobody. */
  test("a missing user is former, maybe an agent, or unknown after a failed read", () => {
    expect(personReference(t, "u-x", people)).toEqual({
      kind: "known",
      name: "A former member",
      agent: false,
    });
    expect(personReference(t, "u-x", { ...people, agentsKnown: false })).toEqual({
      kind: "known",
      name: "An agent or a former member",
      agent: false,
    });
    expect(personReference(t, "u-x", { ...people, failed: true })).toEqual({
      kind: "known",
      name: null,
      agent: false,
    });
  });
});

describe("approvalState", () => {
  type Change = Parameters<typeof approvalState>[0];
  const approve = {
    id: "r-9",
    versionId: "v-1",
    reviewerId: "u-bob",
    decision: "APPROVE" as const,
    comment: null,
    createdAt: "2026-10-25T09:00:00Z",
  };
  const change = (
    status: string,
    reviews: Change["reviews"] = [],
    source = "MANUAL",
    requiredRole: Change["requiredRole"] = "ADMIN"
  ): Change => ({
    version: { status, source } as Change["version"],
    requiredRole,
    reviews,
  });

  test("only a change in review waits for a role", () => {
    expect(approvalState(change("IN_REVIEW", [], "MANUAL", "OWNER"))).toEqual({
      kind: "needs",
      role: "OWNER",
    });
    expect(approvalState(change("IN_REVIEW"))).toEqual({ kind: "needs", role: "ADMIN" });
    expect(approvalState(change("DRAFT"))).toEqual({ kind: "notSubmitted" });
  });

  /** An approved or superseded change names its approver; a seed was imported without review. */
  test("an approved change names its last approver, a seed reads as imported", () => {
    const earlier = { ...approve, reviewerId: "u-old" };
    expect(approvalState(change("APPROVED", [earlier, approve]))).toEqual({
      kind: "approvedBy",
      reviewerId: "u-bob",
      name: null,
    });
    expect(approvalState(change("SUPERSEDED", [approve]))).toEqual({
      kind: "approvedBy",
      reviewerId: "u-bob",
      name: null,
    });
    expect(approvalState(change("APPROVED", [], "SEED"))).toEqual({ kind: "imported" });
    expect(approvalState(change("APPROVED"))).toEqual({ kind: "approved" });
  });

  /** The approver the version records wins over the reviews, and either one carries the sent name. */
  test("the recorded approver wins, and the approval review gives its reviewer's name", () => {
    const recorded: Change = {
      ...change("APPROVED", [approve]),
      version: {
        status: "APPROVED",
        source: "MANUAL",
        approvedBy: "u-ann",
        approvedByName: "Ann",
      } as Change["version"],
    };
    expect(approvalState(recorded)).toEqual({
      kind: "approvedBy",
      reviewerId: "u-ann",
      name: "Ann",
    });
    expect(
      approvalState(change("APPROVED", [{ ...approve, reviewerName: "Bob Builder" }]))
    ).toEqual({ kind: "approvedBy", reviewerId: "u-bob", name: "Bob Builder" });
  });
});

describe("changeMoment", () => {
  const version = {
    status: "IN_REVIEW" as const,
    createdAt: "2026-10-01T00:00:00Z",
    submittedAt: "2026-10-02T00:00:00Z",
    decidedAt: "2026-10-03T00:00:00Z",
    updatedAt: "2026-10-09T00:00:00Z",
  };

  /** A superseded version's update time moves when its successor is approved, so it is never shown. */
  test("each status shows the moment that matters, never a superseded version's update time", () => {
    expect(changeMoment(version)).toEqual({ kind: "submitted", at: "2026-10-02T00:00:00Z" });
    expect(changeMoment({ ...version, status: "SUPERSEDED" })).toEqual({
      kind: "approved",
      at: "2026-10-03T00:00:00Z",
    });
    expect(changeMoment({ ...version, status: "APPROVED" })).toEqual({
      kind: "approved",
      at: "2026-10-03T00:00:00Z",
    });
    expect(changeMoment({ ...version, status: "DRAFT" })).toEqual({
      kind: "edited",
      at: "2026-10-09T00:00:00Z",
    });
  });
});
