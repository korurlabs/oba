import { describe, expect, test } from "bun:test";
import type { DiscoverySourceResponse } from "../schemas";
import { makeAsset } from "../testing/make-asset";
import {
  assetProviderScope,
  assetProviderUrl,
  isAssetMissing,
  isRetiredButSeen,
  lastSucceededBySource,
} from "./asset-discovery";

function source(overrides: Partial<DiscoverySourceResponse>): DiscoverySourceResponse {
  return {
    source: "AZURE",
    lastRunAt: null,
    lastSucceededAt: null,
    lastError: null,
    running: false,
    newCount: 0,
    missingCount: 0,
    ...overrides,
  };
}

const lastSucceeded = lastSucceededBySource([
  source({ source: "AZURE", lastSucceededAt: "2026-12-07T05:00:00Z" }),
  source({ source: "GITHUB", lastSucceededAt: null, lastError: "GITHUB_UNAVAILABLE" }),
]);

describe("lastSucceededBySource", () => {
  test("keeps only the sources that once read everything", () => {
    expect([...lastSucceeded.entries()]).toEqual([["AZURE", "2026-12-07T05:00:00Z"]]);
  });
});

describe("isAssetMissing", () => {
  test("a find last seen before the last complete read of its source is missing", () => {
    const find = makeAsset({ source: "AZURE", lastSeenAt: "2026-12-03T05:00:00Z" });
    expect(isAssetMissing(find, lastSucceeded)).toBe(true);
    expect(isAssetMissing({ ...find, lastSeenAt: "2026-12-07T05:00:00Z" }, lastSucceeded)).toBe(
      false
    );
  });

  test("a source without a complete read never makes a find missing", () => {
    const find = makeAsset({ source: "GITHUB", lastSeenAt: "2026-01-01T00:00:00Z" });
    expect(isAssetMissing(find, lastSucceeded)).toBe(false);
  });

  test("an asset added by hand is never missing", () => {
    expect(isAssetMissing(makeAsset(), lastSucceeded)).toBe(false);
  });
});

describe("isRetiredButSeen", () => {
  test("a retired find its source still returns is flagged; a missing one is not", () => {
    const retired = makeAsset({
      source: "AZURE",
      status: "RETIRED",
      lastSeenAt: "2026-12-07T05:00:00Z",
    });
    expect(isRetiredButSeen(retired, lastSucceeded)).toBe(true);
    expect(
      isRetiredButSeen({ ...retired, lastSeenAt: "2026-12-01T05:00:00Z" }, lastSucceeded)
    ).toBe(false);
    expect(isRetiredButSeen({ ...retired, status: "ACTIVE" }, lastSucceeded)).toBe(false);
    expect(isRetiredButSeen(makeAsset({ status: "RETIRED" }), lastSucceeded)).toBe(false);
  });
});

describe("assetProviderScope", () => {
  test("an Azure resource lives in its group, else its subscription", () => {
    expect(
      assetProviderScope(
        makeAsset({ source: "AZURE", resourceGroup: "korur-prod", subscriptionId: "sub-1" })
      )
    ).toBe("korur-prod");
    expect(assetProviderScope(makeAsset({ source: "AZURE", subscriptionId: "sub-1" }))).toBe(
      "sub-1"
    );
  });

  test("a GitHub repository lives in its organization", () => {
    const repository = makeAsset({
      source: "GITHUB",
      resourceType: "GITHUB_REPOSITORY",
      resourceName: "korurlabs/oba",
    });
    expect(assetProviderScope(repository)).toBe("korurlabs");
    expect(
      assetProviderScope({
        ...repository,
        resourceType: "GITHUB_ORGANIZATION",
        resourceName: "korurlabs",
      })
    ).toBe("korurlabs");
    expect(assetProviderScope(makeAsset())).toBeNull();
  });
});

describe("assetProviderUrl", () => {
  test("links an Azure resource id to the portal and a GitHub name to GitHub", () => {
    const id =
      "/subscriptions/1111/resourcegroups/korur-prod/providers/microsoft.keyvault/vaults/kv";
    expect(assetProviderUrl(makeAsset({ source: "AZURE", externalId: id }))).toBe(
      `https://portal.azure.com/#resource${id}`
    );
    expect(assetProviderUrl(makeAsset({ source: "GITHUB", resourceName: "korurlabs/oba" }))).toBe(
      "https://github.com/korurlabs/oba"
    );
  });

  test("builds no link from a value of another shape", () => {
    expect(
      assetProviderUrl(makeAsset({ source: "AZURE", externalId: "javascript:alert(1)" }))
    ).toBeNull();
    expect(
      assetProviderUrl(makeAsset({ source: "GITHUB", resourceName: "evil.com/x/../y" }))
    ).toBeNull();
    expect(assetProviderUrl(makeAsset())).toBeNull();
  });
});
