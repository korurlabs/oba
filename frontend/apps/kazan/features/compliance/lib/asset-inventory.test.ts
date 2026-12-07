import { describe, expect, test } from "bun:test";
import { assetLabel, isInventoryAsset } from "./asset-inventory";

describe("assetLabel", () => {
  test("names an asset by its key", () => {
    expect(assetLabel({ key: "KAST-07", name: "Domain names" })).toBe("KAST-07");
  });

  test("names a discovered find without a key by its name", () => {
    expect(assetLabel({ key: null, name: "korur-prod-aks" })).toBe("korur-prod-aks");
  });
});

describe("isInventoryAsset", () => {
  test("an asset added by hand belongs to the inventory", () => {
    expect(isInventoryAsset({ source: "MANUAL", discoveryStatus: null })).toBe(true);
  });

  test("a discovered asset belongs to it only once taken into scope", () => {
    expect(isInventoryAsset({ source: "AZURE", discoveryStatus: "IN_SCOPE" })).toBe(true);
    expect(isInventoryAsset({ source: "GITHUB", discoveryStatus: "NEW" })).toBe(false);
    expect(isInventoryAsset({ source: "AZURE", discoveryStatus: "LINKED" })).toBe(false);
    expect(isInventoryAsset({ source: "GITHUB", discoveryStatus: "IGNORED" })).toBe(false);
  });
});
