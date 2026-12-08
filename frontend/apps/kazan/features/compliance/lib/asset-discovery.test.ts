import { describe, expect, test } from "bun:test";
import { makeAsset } from "../testing/make-asset";
import { assetProviderScope, assetProviderUrl, isRetiredButSeen } from "./asset-discovery";

describe("isRetiredButSeen", () => {
  test("a retired find its source still returns is flagged; a missing one is not", () => {
    const retired = makeAsset({
      source: "AZURE",
      status: "RETIRED",
      lastSeenAt: "2026-12-07T05:00:00Z",
    });
    expect(isRetiredButSeen(retired)).toBe(true);
    expect(isRetiredButSeen({ ...retired, missing: true })).toBe(false);
    expect(isRetiredButSeen({ ...retired, status: "ACTIVE" })).toBe(false);
    expect(isRetiredButSeen(makeAsset({ status: "RETIRED" }))).toBe(false);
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
