import { describe, expect, test } from "bun:test";
import { assetLabel, assetOption, assetPickerParams } from "./asset-inventory";

describe("assetLabel", () => {
  test("names an asset by its key", () => {
    expect(assetLabel({ key: "KAST-07", name: "Domain names" })).toBe("KAST-07");
  });

  test("names a discovered find without a key by its name", () => {
    expect(assetLabel({ key: null, name: "korur-prod-aks" })).toBe("korur-prod-aks");
  });
});

describe("assetOption", () => {
  test("labels an asset by key and name, a find without a key by its name", () => {
    expect(assetOption({ id: "a1", key: "KAST-07", name: "Domain names" })).toEqual({
      value: "a1",
      label: "KAST-07 · Domain names",
    });
    expect(assetOption({ id: "a2", key: null, name: "korur-prod-aks" }).label).toBe(
      "korur-prod-aks"
    );
  });
});

describe("assetPickerParams", () => {
  test("asks the server for the first page of the inventory by key", () => {
    expect(assetPickerParams("")).toEqual({
      page: 1,
      amount: 50,
      inventory: true,
      sortBy: "key",
      sortDirection: "asc",
    });
  });

  test("sends a trimmed search and the status, and no blank search", () => {
    const params = assetPickerParams("  vault ", "ACTIVE");
    expect(params.search).toBe("vault");
    expect(params.status).toBe("ACTIVE");
    expect("search" in assetPickerParams("   ")).toBe(false);
  });

  test("cuts a search to the server's limit", () => {
    expect(assetPickerParams("x".repeat(300)).search).toHaveLength(255);
  });
});
