import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import en from "@/locales/en.json";
import nl from "@/locales/nl.json";
import tr from "@/locales/tr.json";
import {
  APPLE_UPLOAD_MAX_BYTES,
  KNOWN_APPLE_ERRORS,
  isAppleUploadTooLarge,
  isKnownAppleError,
  knownAppleErrorOf,
} from "./apple-errors";

describe("Apple connection errors", () => {
  test("every known code has its own sentence in every language", () => {
    for (const messages of [en, nl, tr]) {
      for (const code of KNOWN_APPLE_ERRORS) {
        expect(messages.integrations.apple.errors[code]).toBeString();
      }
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

  test("an upload above 64 KiB is too large, one at the limit is not", () => {
    expect(isAppleUploadTooLarge({ size: APPLE_UPLOAD_MAX_BYTES })).toBe(false);
    expect(isAppleUploadTooLarge({ size: APPLE_UPLOAD_MAX_BYTES + 1 })).toBe(true);
  });
});
