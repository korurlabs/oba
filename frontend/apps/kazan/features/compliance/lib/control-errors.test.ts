import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import { controlErrorKey, isControlNotFound, isControlStale } from "./control-errors";

describe("controlErrorKey", () => {
  test.each([
    ["KAZ_STA_020", "duplicateName"],
    ["KAZ_NOT_020", "notFound"],
    ["ORG_SEC_003", "notAllowed"],
    ["GEN_VAL_001", "invalid"],
    ["KAZ_STA_031", "stale"],
  ])("%s maps to %s", (code, key) => {
    expect(controlErrorKey(new ApiError("refused", { code }))).toBe(key as "invalid");
  });

  test("an unknown code, no code and a plain error give null", () => {
    expect(controlErrorKey(new ApiError("refused", { code: "OTHER_001" }))).toBeNull();
    expect(controlErrorKey(new ApiError("refused", { status: 500 }))).toBeNull();
    expect(controlErrorKey(new Error("boom"))).toBeNull();
    expect(controlErrorKey(undefined)).toBeNull();
  });
});

describe("isControlNotFound", () => {
  test("is true only for the not-found code", () => {
    expect(isControlNotFound(new ApiError("gone", { code: "KAZ_NOT_020", status: 404 }))).toBe(
      true
    );
    expect(isControlNotFound(new ApiError("dup", { code: "KAZ_STA_020" }))).toBe(false);
    expect(isControlNotFound(new Error("gone"))).toBe(false);
  });
});

describe("isControlStale", () => {
  test("is true only for the stale-version code", () => {
    expect(
      isControlStale(
        new ApiError("stale", {
          code: "KAZ_STA_031",
          status: 409,
          errorValues: { controlId: "c-1", version: 4 },
        })
      )
    ).toBe(true);
    expect(isControlStale(new ApiError("dup", { code: "KAZ_STA_020", status: 409 }))).toBe(false);
    expect(isControlStale(new Error("stale"))).toBe(false);
  });
});
