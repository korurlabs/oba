import { describe, expect, test } from "bun:test";
import {
  REGISTER_KEY_MAX_LENGTH,
  REGISTER_SEARCH_MAX_LENGTH,
  assetListParamsSchema,
  evidenceListParamsSchema,
} from "../schemas";
import { ASSET_KEYS, RISK_KEYS } from "./query-keys";
import {
  loadAssetFilterParams,
  loadEvidenceFilterParams,
  loadRiskFilterParams,
  toAssetListParams,
  toEvidenceListParams,
  toRiskListParams,
} from "./register-filter-params";

describe("toAssetListParams", () => {
  test("an empty URL asks for every asset by key", () => {
    expect(toAssetListParams(loadAssetFilterParams(""))).toEqual({
      sortBy: "key",
      sortDirection: "asc",
    });
  });

  test("sends the search trimmed and the filters as they are", () => {
    expect(
      toAssetListParams(
        loadAssetFilterParams("?search=%20vault%20&category=INFORMATION&status=ACTIVE&sortBy=name")
      )
    ).toEqual({
      search: "vault",
      category: "INFORMATION",
      status: "ACTIVE",
      sortBy: "name",
      sortDirection: "asc",
    });
  });

  test("an unknown filter or sort value falls back to the default", () => {
    expect(
      toAssetListParams(
        loadAssetFilterParams("?category=CAR&status=gone&sortBy=weight&sortDirection=up&search=%20")
      )
    ).toEqual({ sortBy: "key", sortDirection: "asc" });
  });

  test("the prefetch key and the hook key agree", () => {
    const fromServer = toAssetListParams(loadAssetFilterParams("?search=vault"));
    const fromClient = toAssetListParams(loadAssetFilterParams("?search=vault&selected=a-1"));
    expect(ASSET_KEYS.list(fromServer)).toEqual(ASSET_KEYS.list(fromClient));
  });
});

describe("toRiskListParams", () => {
  test("an empty URL asks for the highest score first", () => {
    expect(toRiskListParams(loadRiskFilterParams(""))).toEqual({
      sortBy: "score",
      sortDirection: "desc",
    });
  });

  test("sends the asset filter as assetId and keeps the heat map cell in the browser", () => {
    const filters = loadRiskFilterParams(
      "?asset=a-1&status=OPEN&treatment=REDUCTION&likelihood=3&impact=5"
    );
    expect(filters.likelihood).toBe(3);
    expect(filters.impact).toBe(5);
    expect(toRiskListParams(filters)).toEqual({
      status: "OPEN",
      treatment: "REDUCTION",
      assetId: "a-1",
      sortBy: "score",
      sortDirection: "desc",
    });
    expect(RISK_KEYS.list(toRiskListParams(filters))).toEqual(
      RISK_KEYS.list(
        toRiskListParams(loadRiskFilterParams("?asset=a-1&status=OPEN&treatment=REDUCTION"))
      )
    );
  });
});

describe("toEvidenceListParams", () => {
  test("an empty URL asks for the latest collected first", () => {
    expect(toEvidenceListParams(loadEvidenceFilterParams(""))).toEqual({
      sortBy: "collectedAt",
      sortDirection: "desc",
    });
  });

  test("sends the type filter and the sort", () => {
    expect(
      toEvidenceListParams(
        loadEvidenceFilterParams("?type=PULL_REQUEST&sortBy=key&sortDirection=asc&search=deploy")
      )
    ).toEqual({ search: "deploy", type: "PULL_REQUEST", sortBy: "key", sortDirection: "asc" });
  });

  test("a search longer than the server allows is cut to its limit", () => {
    const params = toEvidenceListParams(loadEvidenceFilterParams(`?search=${"a".repeat(300)}`));
    expect(params.search).toHaveLength(REGISTER_SEARCH_MAX_LENGTH);
    expect(evidenceListParamsSchema.safeParse(params).success).toBe(true);
  });

  test("the list query refuses a search or key over the server's limits", () => {
    const base = { sortBy: "key", sortDirection: "asc" } as const;
    expect(
      assetListParamsSchema.safeParse({
        ...base,
        search: "a".repeat(REGISTER_SEARCH_MAX_LENGTH + 1),
      }).success
    ).toBe(false);
    expect(
      assetListParamsSchema.safeParse({ ...base, key: "K".repeat(REGISTER_KEY_MAX_LENGTH + 1) })
        .success
    ).toBe(false);
    expect(assetListParamsSchema.safeParse({ ...base, key: "BM-03" }).success).toBe(true);
  });
});
