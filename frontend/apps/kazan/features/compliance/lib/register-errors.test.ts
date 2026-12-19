import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import en from "@/locales/en.json";
import nl from "@/locales/nl.json";
import tr from "@/locales/tr.json";
import {
  ASSET_ERROR_CODES,
  EVIDENCE_ERROR_CODES,
  POLICY_ERROR_CODES,
  RISK_ERROR_CODES,
} from "../schemas";
import {
  assetDeleteRiskKeys,
  assetErrorKey,
  evidenceErrorKey,
  policyErrorKey,
  riskErrorKey,
} from "./register-errors";

describe("riskErrorKey", () => {
  test.each([
    ["KAZ_NOT_026", "notFound"],
    ["KAZ_VAL_070", "justificationRequired"],
    ["KAZ_VAL_076", "controlNotFound"],
    ["KAZ_VAL_097", "reviewDateInFuture"],
    ["KAZ_VAL_098", "nextReviewOutOfRange"],
    ["KAZ_VAL_099", "reviewerNotMember"],
    ["KAZ_VAL_100", "ownerNotMember"],
    ["KAZ_VAL_102", "ownerInternalAuditor"],
    ["KAZ_VAL_109", "reviewOutcomeReserved"],
    ["KAZ_SEC_015", "notOwner"],
    ["KAZ_STA_033", "stale"],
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

  test("a refused drill ticket is named, apart from a source of the wrong shape", () => {
    expect(evidenceErrorKey(new ApiError("refused", { code: "KAZ_VAL_087" }))).toBe(
      "drillTicketInvalid"
    );
    expect(evidenceErrorKey(new ApiError("refused", { code: "KAZ_VAL_074" }))).toBe(
      "sourceInvalid"
    );
  });

  test("a drill cited as a ticket and a drill evidence without its control are named", () => {
    expect(evidenceErrorKey(new ApiError("refused", { code: "KAZ_VAL_091" }))).toBe(
      "ticketIsDrill"
    );
    expect(evidenceErrorKey(new ApiError("refused", { code: "KAZ_VAL_092" }))).toBe(
      "drillControlMissing"
    );
  });

  test("the drill refusals tell the reader what to do in EN, TR and NL", () => {
    for (const messages of [en, tr, nl]) {
      const errors = messages.compliance.evidence.errors;
      expect(errors.ticketIsDrill).not.toBe(errors.drillTicketInvalid);
      expect(errors.drillControlMissing).not.toBe(errors.controlNotFound);
    }
    expect(en.compliance.evidence.errors.ticketIsDrill).toContain("Drill evidence");
    expect(en.compliance.evidence.errors.drillControlMissing).toContain("Add that control again");
  });

  test("an asset that risks link to is refused in the app's words", () => {
    expect(assetErrorKey(new ApiError("refused", { code: "KAZ_STA_026" }))).toBe("hasRisks");
    expect(assetErrorKey(new ApiError("refused", { code: "KAZ_VAL_105" }))).toBe("ownerNotMember");
    expect(assetErrorKey(new ApiError("refused", { code: "KAZ_VAL_110" }))).toBe(
      "supplierNotSupplier"
    );
  });

  test("a policy owner who is no active member is refused in the app's words", () => {
    expect(policyErrorKey(new ApiError("refused", { code: "KAZ_VAL_111" }))).toBe("ownerNotMember");
  });
});

describe("assetDeleteRiskKeys", () => {
  test("reads the keys of the risks that hold the asset", () => {
    const error = new ApiError("refused", {
      code: "KAZ_STA_026",
      errorValues: { riskKeys: ["KRSK-03", "KRSK-11"] },
    });
    expect(assetDeleteRiskKeys(error)).toEqual(["KRSK-03", "KRSK-11"]);
  });

  test("drops values that are not keys and gives an empty list without them", () => {
    const mixed = new ApiError("refused", { errorValues: { riskKeys: ["KRSK-03", 7, "", null] } });
    expect(assetDeleteRiskKeys(mixed)).toEqual(["KRSK-03"]);
    expect(
      assetDeleteRiskKeys(new ApiError("refused", { errorValues: { riskKeys: "KRSK-03" } }))
    ).toEqual([]);
    expect(assetDeleteRiskKeys(new ApiError("refused", { code: "KAZ_STA_026" }))).toEqual([]);
    expect(assetDeleteRiskKeys(new Error("boom"))).toEqual([]);
  });

  test("the refusal names the keys and offers retiring the asset in EN, TR and NL", () => {
    for (const messages of [en, tr, nl]) {
      expect(messages.compliance.assets.errors.hasRisks).toContain("{keys}");
      expect(messages.compliance.assets.retire.length).toBeGreaterThan(0);
    }
    expect(en.compliance.assets.errors.hasRisks).toContain("Retire the asset instead");
  });
});

describe("error messages", () => {
  test("every error key has its message in EN, TR and NL", () => {
    const sets = [
      ["assets", ASSET_ERROR_CODES],
      ["risks", RISK_ERROR_CODES],
      ["evidence", EVIDENCE_ERROR_CODES],
      ["policies", POLICY_ERROR_CODES],
    ] as const;
    for (const messages of [en, tr, nl]) {
      for (const [namespace, codes] of sets) {
        const errors = messages.compliance[namespace].errors as Record<string, string>;
        for (const key of Object.keys(codes)) expect(errors[key]?.length ?? 0).toBeGreaterThan(0);
      }
    }
  });
});
