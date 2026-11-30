import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import en from "@/locales/en.json";
import { pullRequestApprovalErrorMessage, type PullRequestApprovalErrorMessage } from "./pull-request-approval-errors";

function apiError(status: number, code: string, errorValues: Record<string, unknown> = {}): ApiError {
  return new ApiError(`server message for ${code}`, { status, code, errorValues });
}

/** The message under `pullRequestApprovals` that a key names. */
function messageAt(key: string): unknown {
  return key.split(".").reduce<unknown>((node, part) => {
    if (node && typeof node === "object") return (node as Record<string, unknown>)[part];
    return undefined;
  }, en.pullRequestApprovals);
}

describe("pullRequestApprovalErrorMessage", () => {
  test.each([
    ["PUSHER", "reasons.PUSHER"],
    ["COMMIT_AUTHOR", "reasons.COMMIT_AUTHOR"],
    ["NO_GITHUB_LOGIN", "reasons.NO_GITHUB_LOGIN"],
    ["ALREADY_APPROVED", "reasons.ALREADY_APPROVED"],
    [undefined, "errors.refused"],
    ["SOMETHING_NEW", "errors.refused"],
  ])("a 403 refusal with reason %p says %s", (reason, key) => {
    const error = apiError(403, "KAZ_SEC_012", reason === undefined ? {} : { reason });
    expect(pullRequestApprovalErrorMessage(error, "approve", "acme/api")).toEqual({ key } as PullRequestApprovalErrorMessage);
  });

  test.each([
    [403, "AGT_SEC_002", "errors.agentRefused"],
    [403, "ORG_SEC_003", "errors.roleRefused"],
    [409, "GEN_STA_004", "errors.alreadyApproved"],
    [404, "KAZ_NOT_016", "errors.notConnected"],
    [404, "KAZ_NOT_018", "errors.pullRequestNotFound"],
    [500, "GHB_INT_001", "errors.approvalsAppNotConfigured"],
    [502, "GHB_UPS_002", "errors.credentialsRefused"],
    [503, "GHB_UPS_003", "errors.rateLimited"],
  ])("%d %s says %s", (status, code, key) => {
    expect(pullRequestApprovalErrorMessage(apiError(status, code), "approve", "acme/api")).toEqual({
      key,
    } as PullRequestApprovalErrorMessage);
  });

  test("a 409 conflict names a moved head only when the server names the current head", () => {
    const moved = apiError(409, "GEN_STA_001", {
      headSha: "0123456789abcdef0123456789abcdef01234567",
      currentHeadSha: "fedcba9876543210fedcba9876543210fedcba98",
    });
    expect(pullRequestApprovalErrorMessage(moved, "approve", "acme/api")).toEqual({ key: "errors.headMoved" });
    expect(pullRequestApprovalErrorMessage(apiError(409, "GEN_STA_001"), "approve", "acme/api")).toEqual({
      key: "errors.approvalInProgress",
    });
  });

  test("GitHub unreachable asks to approve again after an approval, and to retry after a read", () => {
    const error = apiError(502, "GHB_UPS_001");
    expect(pullRequestApprovalErrorMessage(error, "approve", "acme/api")).toEqual({ key: "errors.unconfirmed" });
    expect(pullRequestApprovalErrorMessage(error, "view", "acme/api")).toEqual({ key: "errors.unreachable" });
  });

  describe("a 422", () => {
    test("names the commit without a GitHub login by its short SHA", () => {
      const error = apiError(422, "GEN_VAL_001", { commitSha: "0123456789abcdef0123456789abcdef01234567" });
      expect(pullRequestApprovalErrorMessage(error, "approve", "acme/api")).toEqual({
        key: "errors.commitWithoutLogin",
        values: { commitSha: "0123456" },
      });
    });

    test("names the commit limit", () => {
      const error = apiError(422, "GEN_VAL_001", { commitLimit: 250 });
      expect(pullRequestApprovalErrorMessage(error, "view", "acme/api")).toEqual({
        key: "errors.commitsIncomplete",
        values: { limit: "250" },
      });
    });

    test("says the repository is not listed when the server echoes the repository sent", () => {
      const error = apiError(422, "GEN_VAL_001", { repository: "Acme/API" });
      expect(pullRequestApprovalErrorMessage(error, "approve", "acme/api")).toEqual({
        key: "errors.repositoryNotListed",
      });
    });

    test("leaves a field error to the server's message", () => {
      const error = apiError(422, "GEN_VAL_001", { repository: "must not be blank" });
      expect(pullRequestApprovalErrorMessage(error, "approve", "acme/api")).toBeNull();
      expect(pullRequestApprovalErrorMessage(apiError(422, "GEN_VAL_001", { headSha: "bad" }), "approve", "acme/api")).toBeNull();
    });
  });

  test("leaves an unknown code and a failure without a code to the server's message", () => {
    expect(pullRequestApprovalErrorMessage(apiError(500, "GEN_INT_999"), "view", "acme/api")).toBeNull();
    expect(pullRequestApprovalErrorMessage(new ApiError("network down"), "view", "acme/api")).toBeNull();
    expect(pullRequestApprovalErrorMessage(new Error("boom"), "view", "acme/api")).toBeNull();
  });

  test("every key it can answer has words in the messages", () => {
    const errors: ApiError[] = [
      apiError(403, "KAZ_SEC_012"),
      apiError(403, "AGT_SEC_002"),
      apiError(403, "ORG_SEC_003"),
      apiError(409, "GEN_STA_001"),
      apiError(409, "GEN_STA_001", { currentHeadSha: "fedcba9876543210fedcba9876543210fedcba98" }),
      apiError(409, "GEN_STA_004"),
      apiError(422, "GEN_VAL_001", { commitSha: "abc" }),
      apiError(422, "GEN_VAL_001", { commitLimit: 250 }),
      apiError(422, "GEN_VAL_001", { repository: "acme/api" }),
      apiError(404, "KAZ_NOT_016"),
      apiError(404, "KAZ_NOT_018"),
      apiError(500, "GHB_INT_001"),
      apiError(502, "GHB_UPS_001"),
      apiError(502, "GHB_UPS_002"),
      apiError(503, "GHB_UPS_003"),
    ];
    for (const error of errors) {
      for (const context of ["view", "approve"] as const) {
        const message = pullRequestApprovalErrorMessage(error, context, "acme/api");
        expect(message).not.toBeNull();
        expect(messageAt(message?.key ?? "")).toBeString();
      }
    }
  });
});
