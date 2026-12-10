import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import { POSITIONS_FORM_ERROR_CODES, positionsRefusalOf } from "./member-positions-error";

function refusal(status: number, code: string) {
  return positionsRefusalOf(new ApiError("refused", { status, code }));
}

describe("positionsRefusalOf", () => {
  test("a list the API refuses is shown on the field", () => {
    expect(refusal(422, "GEN_VAL_001")).toEqual({
      target: "field",
      messageKey: "members.positionsInvalid",
    });
  });

  test("positions for an agent are the dialog's error", () => {
    expect(refusal(422, "AGT_VAL_001")).toEqual({
      target: "dialog",
      messageKey: "members.positionsAgent",
    });
  });

  test("a body the API could not read is the dialog's error", () => {
    expect(refusal(400, "GEN_API_001")).toEqual({
      target: "dialog",
      messageKey: "members.positionsBadRequest",
    });
  });

  test.each(["AGT_SEC_002", "ORG_SEC_003", "GEN_SEC_003", "ORG_SEC_001"])(
    "the 403 %s is the dialog's error",
    (code) => {
      expect(refusal(403, code)).toEqual({
        target: "dialog",
        messageKey: "members.positionsForbidden",
      });
    }
  );

  test("any other failure is left to the toast", () => {
    expect(refusal(404, "ORG_NOT_002")).toBeNull();
    expect(refusal(500, "GEN_API_002")).toBeNull();
    expect(positionsRefusalOf(new Error("Network Error"))).toBeNull();
    expect(positionsRefusalOf(null)).toBeNull();
  });

  test("the hook skips its toast for exactly the codes the dialog shows", () => {
    expect([...POSITIONS_FORM_ERROR_CODES].sort()).toEqual(
      [
        "AGT_SEC_002",
        "AGT_VAL_001",
        "GEN_API_001",
        "GEN_SEC_003",
        "GEN_VAL_001",
        "ORG_SEC_001",
        "ORG_SEC_003",
      ].sort()
    );
  });
});
