import { describe, expect, test } from "bun:test";
import en from "@/locales/en.json";
import {
  pullRequestApprovalRequestSchema,
  pullRequestApprovalViewResponseSchema,
  pullRequestReferenceFormSchema,
  PullRequestApprovalRefusalSchema,
} from "./index";

const HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";

/** A view as the server sends it for a reader who may not approve. */
const viewPayload = {
  repositoryFullName: "acme/api",
  number: 42,
  headSha: HEAD_SHA,
  authorLogin: "octo-author",
  pusherLogins: ["octo-author", "octo-pusher"],
  commitAuthorLogins: ["octo-author"],
  warnings: ["AGENTS.md", ".github/copilot-instructions.md"],
  changedFilesComplete: false,
  linkedTicketKey: "ABC-7",
  approval: {
    id: "a1",
    repositoryFullName: "acme/api",
    number: 42,
    headSha: HEAD_SHA,
    checkRunId: null,
    warnings: [],
    approvedAt: "2026-11-30T09:00:00Z",
    approvedById: "u1",
    approvedByFirstName: null,
    approvedByLastName: null,
  },
  canApprove: false,
  reason: "PUSHER",
};

describe("pullRequestApprovalViewResponseSchema", () => {
  test("reads the view with a pending approval and a refusal", () => {
    const view = pullRequestApprovalViewResponseSchema.parse(viewPayload);
    expect(view.pusherLogins).toEqual(["octo-author", "octo-pusher"]);
    expect(view.approval?.checkRunId).toBeNull();
    expect(view.reason).toBe("PUSHER");
  });

  test("reads a view the reader may approve, with no approval and no ticket", () => {
    const view = pullRequestApprovalViewResponseSchema.parse({
      ...viewPayload,
      linkedTicketKey: null,
      approval: null,
      canApprove: true,
      reason: null,
    });
    expect(view.canApprove).toBe(true);
    expect(view.reason).toBeNull();
  });

  test("refuses a reason the server does not send", () => {
    expect(pullRequestApprovalViewResponseSchema.safeParse({ ...viewPayload, reason: "BUSY" }).success).toBe(false);
  });

  test("every refusal has its words in the messages", () => {
    for (const reason of PullRequestApprovalRefusalSchema.options) {
      expect(en.pullRequestApprovals.reasons[reason]).toBeString();
    }
  });
});

describe("pullRequestApprovalRequestSchema", () => {
  test("takes a full lower-case commit SHA", () => {
    expect(
      pullRequestApprovalRequestSchema.safeParse({ repository: "acme/api", number: 42, headSha: HEAD_SHA }).success,
    ).toBe(true);
  });

  test.each([HEAD_SHA.slice(0, 7), HEAD_SHA.toUpperCase(), `${HEAD_SHA}0`])("refuses the head %s", (headSha) => {
    expect(pullRequestApprovalRequestSchema.safeParse({ repository: "acme/api", number: 42, headSha }).success).toBe(
      false,
    );
  });

  test("refuses a number below one", () => {
    expect(
      pullRequestApprovalRequestSchema.safeParse({ repository: "acme/api", number: 0, headSha: HEAD_SHA }).success,
    ).toBe(false);
  });
});

describe("pullRequestReferenceFormSchema", () => {
  test.each(["https://github.com/acme/api/pull/42", "acme/api#42"])("takes %s", (reference) => {
    expect(pullRequestReferenceFormSchema.safeParse({ reference }).success).toBe(true);
  });

  test("asks for a URL when the field is empty", () => {
    const result = pullRequestReferenceFormSchema.safeParse({ reference: "   " });
    expect(result.success).toBe(false);
    expect(result.error?.issues[0]?.message).toBe("pullRequestApprovals.open.required");
  });

  test("names a text that is no pull request as invalid", () => {
    const result = pullRequestReferenceFormSchema.safeParse({ reference: "https://github.com/acme/api" });
    expect(result.success).toBe(false);
    expect(result.error?.issues[0]?.message).toBe("pullRequestApprovals.open.invalid");
  });

  test("its message keys exist", () => {
    expect(en.pullRequestApprovals.open.required).toBeString();
    expect(en.pullRequestApprovals.open.invalid).toBeString();
  });
});
