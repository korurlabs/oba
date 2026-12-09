import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import { hasRole, type OrganizationRole } from "@/lib/identity/schemas";
import en from "@/locales/en.json";

import type { ChangeDetailResponse } from "../schemas";
import { approverText, reviewActions } from "./change-data";

// The real English messages, so each reason is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "changes" });

type Detail = Parameters<typeof reviewActions>[1];

function detail(over: Partial<Omit<Detail, "version">> & { proposedBy?: string; status?: string }) {
  const { proposedBy = "user-ada", status = "IN_REVIEW", ...rest } = over;
  return {
    version: { status, proposedBy } as ChangeDetailResponse["version"],
    requiredRole: "ADMIN",
    violations: [],
    canApprove: true,
    canReview: true,
    ...rest,
  } as Detail;
}

const as = (role: OrganizationRole, id = "user-me") => ({
  me: { id },
  can: (required: OrganizationRole) => hasRole(role, required),
});

const ROLES: OrganizationRole[] = ["MEMBER", "ADMIN", "OWNER"];
const STATUSES = ["DRAFT", "APPROVED", "REJECTED", "SUPERSEDED"];

describe("review buttons per role and status", () => {
  /** A member never gets a review control, whatever the server allows. */
  test("a member sees nothing, whatever the server permits", () => {
    for (const status of ["IN_REVIEW", ...STATUSES]) {
      const actions = reviewActions(t, detail({ status }), as("MEMBER"));
      expect([actions.approve.kind, actions.reject.kind, actions.comment.kind]).toEqual([
        "hidden",
        "hidden",
        "hidden",
      ]);
    }
  });

  /** No role gets a review control on a change that is not in review. */
  test("no role sees a review control outside IN_REVIEW", () => {
    for (const role of ROLES) {
      for (const status of STATUSES) {
        expect(reviewActions(t, detail({ status }), as(role)).approve.kind).toBe("hidden");
      }
    }
  });

  /** An admin and an owner both get every control of an ordinary change in review. */
  test("an admin and an owner both see the controls of an ordinary change", () => {
    for (const role of ["ADMIN", "OWNER"] as const) {
      const actions = reviewActions(t, detail({}), as(role));
      expect([actions.approve.kind, actions.reject.kind, actions.comment.kind]).toEqual([
        "enabled",
        "enabled",
        "enabled",
      ]);
    }
  });
});

describe("plugin and executable code needs an owner", () => {
  const executable = detail({ requiredRole: "OWNER", canApprove: false });

  /** An admin cannot approve executable code, is told why, and may still reject and comment. */
  test("an admin sees Approve greyed out with the owner reason, and still rejects and comments", () => {
    const actions = reviewActions(t, executable, as("ADMIN"));
    expect(actions.approve).toEqual({
      kind: "disabled",
      reason:
        "This change touches executable code, hooks or permissions; only an owner approves it.",
    });
    expect(actions.reject.kind).toBe("enabled");
    expect(actions.comment.kind).toBe("enabled");
  });

  /** An owner the server lets approve executable code gets an enabled Approve. */
  test("an owner who the server lets approve sees Approve enabled", () => {
    expect(
      reviewActions(t, detail({ requiredRole: "OWNER", canApprove: true }), as("OWNER")).approve
        .kind
    ).toBe("enabled");
  });

  /** An owner refused for a broken rule is told about the rule, not about the owner role. */
  test("the owner reason is not given to an owner refused for another cause", () => {
    const actions = reviewActions(
      t,
      detail({ requiredRole: "OWNER", canApprove: false, violations: [{ path: "a", rule: "X" }] }),
      as("OWNER")
    );
    expect(actions.approve.kind === "disabled" && actions.approve.reason).toContain(
      "breaks the rules"
    );
  });

  /** approverText names who may approve from the role the change requires. */
  test("the approver is named from the required role", () => {
    expect(approverText(t, "OWNER")).toBe("An owner");
    expect(approverText(t, "ADMIN")).toBe("An admin or owner");
  });
});

describe("the proposer rule", () => {
  /** The proposer, admin or owner, gets all three controls greyed out with the proposer reason. */
  test("the proposer sees the proposer reason on all three controls, as admin or owner", () => {
    for (const role of ["ADMIN", "OWNER"] as const) {
      const actions = reviewActions(
        t,
        detail({ proposedBy: "user-me", canApprove: false, canReview: false }),
        as(role)
      );
      const reason = "You proposed this change, so another admin or owner reviews it.";
      expect(actions.approve).toEqual({ kind: "disabled", reason });
      expect(actions.reject).toEqual({ kind: "disabled", reason });
      expect(actions.comment).toEqual({ kind: "disabled", reason });
    }
  });

  /** The proposer reason comes before the owner and broken-rule reasons. */
  test("the proposer rule wins over the owner and violation reasons", () => {
    const actions = reviewActions(
      t,
      detail({
        proposedBy: "user-me",
        requiredRole: "OWNER",
        canApprove: false,
        canReview: false,
        violations: [{ path: "a", rule: "X" }],
      }),
      as("ADMIN")
    );
    expect(actions.approve.kind === "disabled" && actions.approve.reason).toContain(
      "You proposed this change"
    );
  });

  /** A reviewer the server refuses for another cause is not told they proposed the change. */
  test("another reviewer is not told they proposed it", () => {
    const actions = reviewActions(
      t,
      detail({ canApprove: false, canReview: false }),
      as("ADMIN", "user-bob")
    );
    expect(actions.reject).toEqual({
      kind: "disabled",
      reason: "You cannot review this change now.",
    });
    expect(actions.approve.kind === "disabled" && actions.approve.reason).toBe(
      "You cannot approve this change now."
    );
  });

  /** A change without a violations list still gives a greyed-out Approve instead of a crash. */
  test("a change without a violations list is handled", () => {
    const actions = reviewActions(
      t,
      detail({ canApprove: false, violations: null as unknown as Detail["violations"] }),
      as("ADMIN")
    );
    expect(actions.approve.kind).toBe("disabled");
  });
});
