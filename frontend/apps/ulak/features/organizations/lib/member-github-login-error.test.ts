import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import { GITHUB_LOGIN_FORM_ERROR_CODES, githubLoginRefusalOf } from "./member-github-login-error";

function refusal(status: number, code: string) {
  return githubLoginRefusalOf(new ApiError("refused", { status, code }));
}

describe("githubLoginRefusalOf", () => {
  test("a login another member holds is shown on the field", () => {
    expect(refusal(409, "ORG_STA_007")).toEqual({
      target: "field",
      messageKey: "members.githubLoginTaken",
    });
  });

  test("a login the API finds malformed is shown on the field", () => {
    expect(refusal(422, "GEN_VAL_001")).toEqual({
      target: "field",
      messageKey: "members.githubLoginFormat",
    });
  });

  test("a body the API could not read is the dialog's error", () => {
    expect(refusal(400, "GEN_API_001")).toEqual({
      target: "dialog",
      messageKey: "members.githubLoginBadRequest",
    });
  });

  test.each(["AGT_SEC_002", "ORG_SEC_003", "GEN_SEC_003", "ORG_SEC_001"])(
    "the 403 %s is the dialog's error",
    (code) => {
      expect(refusal(403, code)).toEqual({
        target: "dialog",
        messageKey: "members.githubLoginForbidden",
      });
    }
  );

  test("any other failure is left to the toast", () => {
    expect(refusal(404, "ORG_NOT_002")).toBeNull();
    expect(refusal(500, "GEN_API_002")).toBeNull();
    expect(githubLoginRefusalOf(new Error("Network Error"))).toBeNull();
    expect(githubLoginRefusalOf(null)).toBeNull();
  });

  test("the hook skips its toast for exactly the codes the dialog shows", () => {
    expect([...GITHUB_LOGIN_FORM_ERROR_CODES].sort()).toEqual(
      [
        "AGT_SEC_002",
        "GEN_API_001",
        "GEN_SEC_003",
        "GEN_VAL_001",
        "ORG_SEC_001",
        "ORG_SEC_003",
        "ORG_STA_007",
      ].sort()
    );
  });
});
