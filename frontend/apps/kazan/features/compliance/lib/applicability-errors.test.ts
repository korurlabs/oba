import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import { applicabilityErrorKey } from "./applicability-errors";

describe("applicabilityErrorKey", () => {
  test.each([
    ["KAZ_NOT_024", "notFound"],
    ["KAZ_VAL_067", "justificationRequired"],
    ["ORG_SEC_003", "notAllowed"],
    ["GEN_VAL_001", "invalid"],
  ])("%s maps to %s", (code, key) => {
    expect(applicabilityErrorKey(new ApiError("refused", { code }))).toBe(key as "notFound");
  });

  test("an unknown code and a plain error give null", () => {
    expect(applicabilityErrorKey(new ApiError("refused", { code: "OTHER_001" }))).toBeNull();
    expect(applicabilityErrorKey(new Error("boom"))).toBeNull();
  });
});
