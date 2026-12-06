import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import en from "@/locales/en.json";
import nl from "@/locales/nl.json";
import tr from "@/locales/tr.json";
import { ASSET_ERROR_CODES, EVIDENCE_ERROR_CODES, RISK_ERROR_CODES } from "../schemas";
import { assetErrorKey, evidenceErrorKey, riskErrorKey } from "./register-errors";

describe("riskErrorKey", () => {
  test.each([
    ["KAZ_NOT_026", "notFound"],
    ["KAZ_VAL_069", "approvalInconsistent"],
    ["KAZ_VAL_070", "justificationRequired"],
    ["ORG_SEC_003", "notAllowed"],
    ["GEN_VAL_001", "invalid"],
  ])("%s maps to %s", (code, key) => {
    expect(riskErrorKey(new ApiError("refused", { code }))).toBe(key as "invalid");
  });

  test("an unknown code, no code and a plain error give null", () => {
    expect(riskErrorKey(new ApiError("refused", { code: "OTHER_001" }))).toBeNull();
    expect(riskErrorKey(new ApiError("refused", { status: 500 }))).toBeNull();
    expect(riskErrorKey(new Error("boom"))).toBeNull();
  });
});

describe("asset and evidence error keys", () => {
  test("name the admin and validation refusals", () => {
    expect(assetErrorKey(new ApiError("refused", { code: "ORG_SEC_003" }))).toBe("notAllowed");
    expect(evidenceErrorKey(new ApiError("refused", { code: "GEN_VAL_001" }))).toBe("invalid");
    expect(assetErrorKey(new ApiError("refused", { code: "KAZ_NOT_026" }))).toBeNull();
  });

  test("an asset that risks link to is refused in the app's words", () => {
    expect(assetErrorKey(new ApiError("refused", { code: "KAZ_STA_026" }))).toBe("hasRisks");
  });
});

describe("error messages", () => {
  test("every error key has its message in EN, TR and NL", () => {
    const sets = [
      ["assets", ASSET_ERROR_CODES],
      ["risks", RISK_ERROR_CODES],
      ["evidence", EVIDENCE_ERROR_CODES],
    ] as const;
    for (const messages of [en, tr, nl]) {
      for (const [namespace, codes] of sets) {
        const errors = messages.compliance[namespace].errors as Record<string, string>;
        for (const key of Object.keys(codes)) expect(errors[key]?.length ?? 0).toBeGreaterThan(0);
      }
    }
  });
});
