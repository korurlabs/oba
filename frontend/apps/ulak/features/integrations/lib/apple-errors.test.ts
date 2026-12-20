import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import en from "@/locales/en.json";
import { KNOWN_APPLE_ERRORS, isKnownAppleError, knownAppleErrorOf } from "./apple-errors";

describe("Apple connection errors", () => {
  test("every known code has its own sentence", () => {
    for (const code of KNOWN_APPLE_ERRORS) {
      expect(en.integrations.apple.errors[code]).toBeString();
    }
  });

  test("a refusal with a known code is read, any other is not", () => {
    expect(knownAppleErrorOf(new ApiError("Refused", { status: 502, code: "APL_UPS_002" }))).toBe(
      "APL_UPS_002"
    );
    expect(knownAppleErrorOf(new ApiError("Forbidden", { status: 403, code: "ORG_SEC_003" }))).toBe(
      null
    );
    expect(knownAppleErrorOf(new Error("APL_UPS_002"))).toBe(null);
    expect(isKnownAppleError(null)).toBe(false);
  });
});
