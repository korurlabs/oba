import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import {
  assetReviewErrorKey,
  discoverySyncErrorKey,
  retryAfterSeconds,
  syncCooldownMessage,
} from "./discovery-errors";

/** A refusal as the API client builds it, with the HTTP client's error and its headers as the cause. */
function refusal(status: number, code: string | undefined, headers: Record<string, unknown> = {}) {
  return new ApiError("refused", { status, code, cause: { response: { status, headers } } });
}

describe("assetReviewErrorKey", () => {
  test("names a known refusal of a review", () => {
    expect(assetReviewErrorKey(refusal(409, "KAZ_STA_032"))).toBe("stale");
    expect(assetReviewErrorKey(refusal(409, "KAZ_STA_028"))).toBe("hasRisks");
    expect(assetReviewErrorKey(refusal(404, "KAZ_NOT_029"))).toBe("notDiscovered");
    expect(assetReviewErrorKey(refusal(422, "KAZ_VAL_077"))).toBe("incomplete");
    expect(assetReviewErrorKey(refusal(422, "KAZ_VAL_079"))).toBe("reasonRequired");
    expect(assetReviewErrorKey(refusal(422, "KAZ_VAL_105"))).toBe("ownerNotMember");
  });

  test("leaves any other failure to the server's message", () => {
    expect(assetReviewErrorKey(refusal(500, "GEN_SRV_001"))).toBeNull();
    expect(assetReviewErrorKey(new Error("network"))).toBeNull();
  });
});

describe("discoverySyncErrorKey", () => {
  test("a 429 is the cooldown, with or without its code", () => {
    expect(discoverySyncErrorKey(refusal(429, "GEN_API_004"))).toBe("cooldown");
    expect(discoverySyncErrorKey(refusal(429, undefined))).toBe("cooldown");
  });

  test("every source running is its own refusal", () => {
    expect(discoverySyncErrorKey(refusal(409, "KAZ_STA_029"))).toBe("running");
    expect(discoverySyncErrorKey(refusal(500, undefined))).toBeNull();
  });
});

describe("retryAfterSeconds", () => {
  test("reads the seconds of the header, whatever its case", () => {
    expect(retryAfterSeconds(refusal(429, "GEN_API_004", { "retry-after": "125" }))).toBe(125);
    expect(retryAfterSeconds(refusal(429, "GEN_API_004", { "Retry-After": 7 }))).toBe(7);
  });

  test("reads an HTTP date as the seconds from now, rounded up", () => {
    const now = Date.parse("2026-12-07T10:00:00Z");
    const error = refusal(429, "GEN_API_004", { "retry-after": "Mon, 07 Dec 2026 10:01:30 GMT" });
    expect(retryAfterSeconds(error, now)).toBe(90);
  });

  test("is null when the header is absent, unreadable or the error has no response", () => {
    expect(retryAfterSeconds(refusal(429, "GEN_API_004"))).toBeNull();
    expect(retryAfterSeconds(refusal(429, "GEN_API_004", { "retry-after": "soon" }))).toBeNull();
    expect(retryAfterSeconds(new ApiError("offline"))).toBeNull();
    expect(retryAfterSeconds("not an error")).toBeNull();
  });
});

describe("syncCooldownMessage", () => {
  test("seconds under a minute, whole minutes from there, no figure without the header", () => {
    expect(syncCooldownMessage(42)).toEqual({ key: "cooldownSeconds", seconds: 42 });
    expect(syncCooldownMessage(0)).toEqual({ key: "cooldownSeconds", seconds: 1 });
    expect(syncCooldownMessage(60)).toEqual({ key: "cooldownMinutes", minutes: 1 });
    expect(syncCooldownMessage(241)).toEqual({ key: "cooldownMinutes", minutes: 5 });
    expect(syncCooldownMessage(null)).toEqual({ key: "cooldown" });
  });
});
