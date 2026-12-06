import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import { controlErrorKey, isControlNotFound } from "./control-errors";

describe("controlErrorKey", () => {
  test.each([
    ["KAZ_STA_020", "duplicateName"],
    ["KAZ_NOT_020", "notFound"],
    ["ORG_SEC_003", "notAllowed"],
    ["GEN_VAL_001", "invalid"],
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
