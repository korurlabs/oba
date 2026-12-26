import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import { mailProblemOf } from "./mail-problem";

const refusal = (status?: number, code?: string) => new ApiError("refused", { status, code });

describe("mailProblemOf", () => {
  test.each([
    [refusal(), "offline"],
    [refusal(401, "GEN_AUT_001"), "signInRefused"],
    [refusal(401, "UNAUTHORIZED"), "sessionEnded"],
    [refusal(409, "USER_CHANGED"), "userChanged"],
    [refusal(403, "APP_SEC_001"), "noAccess"],
    [refusal(403, "STW_SEC_001"), "noAccess"],
    [refusal(404, "STW_NOT_001"), "noMailbox"],
    [refusal(403, "MAIL_SEC_002"), "noMailbox"],
    // Only an API token gets this one, which this app never sends.
    [refusal(403, "MAIL_SEC_001"), "failed"],
    [refusal(404, "MAIL_NOT_001"), "mailGone"],
    [refusal(502, "STW_UPS_001"), "unreachable"],
    [refusal(503, "MAIL_UPS_001"), "unreachable"],
    [refusal(504), "unreachable"],
    [refusal(500), "failed"],
    [refusal(404), "failed"],
    [new TypeError("a bug"), "failed"],
  ] as const)("%o is %s", (error, problem) => {
    expect(mailProblemOf(error)).toBe(problem);
  });
});
