import { describe, expect, test } from "bun:test";
import en from "@/locales/en.json";
import { createAssetReviewFormSchema, type AssetReviewFormInput } from "../schemas";
import {
  assetReviewFormDefaults,
  assetReviewFormToRequest,
  canHaveParts,
  isDiscoveredAsset,
  reviewLevelsRequired,
  unlinkPartRequest,
} from "./asset-review";

const complete = {
  id: "a-1",
  version: 3,
  ownerRole: "CTO",
  confidentiality: "HIGH" as const,
  integrity: "HIGH" as const,
  availability: "LOW" as const,
};
const bare = {
  id: "a-2",
  version: 0,
  ownerRole: null,
  confidentiality: null,
  integrity: null,
  availability: null,
};

/** Looks a `compliance` message up in the English file, as the translator would. */
function t(key: string): string {
  let node: unknown = en.compliance;
  for (const part of key.split(".")) node = (node as Record<string, unknown>)[part];
  return typeof node === "string" ? node : key;
}

function parse(values: Partial<AssetReviewFormInput>, levelsRequired: boolean) {
  const form = { ...assetReviewFormDefaults("IN_SCOPE"), ...values };
  return createAssetReviewFormSchema(t, { levelsRequired }).safeParse(form);
}

describe("asset review", () => {
  test("only discovered assets are reviewable", () => {
    expect(isDiscoveredAsset({ source: "MANUAL" })).toBe(false);
    expect(isDiscoveredAsset({ source: "AZURE" })).toBe(true);
  });

  test("owner role and levels are required once a selected asset lacks one", () => {
    expect(reviewLevelsRequired([complete])).toBe(false);
    expect(reviewLevelsRequired([complete, bare])).toBe(true);
    expect(reviewLevelsRequired([{ ...complete, integrity: null }])).toBe(true);
  });

  test("in scope without owner role or levels is refused only when they are required", () => {
    expect(parse({}, false).success).toBe(true);
    const result = parse({}, true);
    expect(result.success).toBe(false);
    const paths = result.error?.issues.map((issue) => issue.path[0]) ?? [];
    expect(paths).toEqual(["ownerRole", "confidentiality", "integrity", "availability"]);
    expect(
      parse(
        { ownerRole: "CTO", confidentiality: "LOW", integrity: "LOW", availability: "LOW" },
        true
      ).success
    ).toBe(true);
  });

  test("linking needs the parent and ignoring needs the reason", () => {
    expect(parse({ discoveryStatus: "LINKED" }, true).error?.issues[0]?.message).toBe(
      en.compliance.assets.review.errors.parentRequired
    );
    expect(parse({ discoveryStatus: "IGNORED", reviewNote: "  " }, true).success).toBe(false);
    expect(parse({ discoveryStatus: "IGNORED", reviewNote: "sandbox" }, true).success).toBe(true);
    expect(parse({ discoveryStatus: "NEW" }, true).success).toBe(true);
  });

  test("the body carries each asset's version and only the fields of the chosen status", () => {
    const values = {
      discoveryStatus: "IN_SCOPE" as const,
      ownerRole: "Lead Engineer",
      confidentiality: "HIGH" as const,
      integrity: "" as const,
      availability: "MEDIUM" as const,
      partOfAssetId: "p-1",
      reviewNote: "left over",
    };
    expect(assetReviewFormToRequest(values, [complete, bare])).toEqual({
      assets: [
        { assetId: "a-1", version: 3 },
        { assetId: "a-2", version: 0 },
      ],
      discoveryStatus: "IN_SCOPE",
      ownerRole: "Lead Engineer",
      confidentiality: "HIGH",
      integrity: null,
      availability: "MEDIUM",
      partOfAssetId: null,
      reviewNote: null,
    });
    expect(
      assetReviewFormToRequest({ ...values, discoveryStatus: "LINKED" }, [complete])
    ).toMatchObject({
      ownerRole: null,
      confidentiality: null,
      partOfAssetId: "p-1",
      reviewNote: null,
    });
    expect(
      assetReviewFormToRequest({ ...values, discoveryStatus: "IGNORED" }, [complete])
    ).toMatchObject({ partOfAssetId: null, reviewNote: "left over", ownerRole: null });
  });
});

describe("canHaveParts", () => {
  test("only an asset of the inventory can have parts", () => {
    expect(canHaveParts({ source: "MANUAL", discoveryStatus: null })).toBe(true);
    expect(canHaveParts({ source: "AZURE", discoveryStatus: "IN_SCOPE" })).toBe(true);
    expect(canHaveParts({ source: "GITHUB", discoveryStatus: "LINKED" })).toBe(false);
    expect(canHaveParts({ source: "AZURE", discoveryStatus: "NEW" })).toBe(false);
  });
});

describe("unlinkPartRequest", () => {
  test("sets the part back to new, based on the version it was read with", () => {
    expect(unlinkPartRequest({ id: "part-1", version: 4 })).toEqual({
      assets: [{ assetId: "part-1", version: 4 }],
      discoveryStatus: "NEW",
      ownerRole: null,
      confidentiality: null,
      integrity: null,
      availability: null,
      partOfAssetId: null,
      reviewNote: null,
    });
  });
});
