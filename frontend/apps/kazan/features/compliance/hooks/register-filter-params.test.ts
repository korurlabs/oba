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
  loadPolicyFilterParams,
  loadRiskFilterParams,
  toAssetListParams,
  toEvidenceListParams,
  toPolicyListParams,
  toRiskListParams,
} from "./register-filter-params";

const ASSET_ID = "3f2b8c1e-6d4a-4f7b-9c2e-1a5d8e9f0b7c";
// A seeded id without an RFC 9562 version, which the server accepts.
const SEEDED_ID = "b0000000-0000-0000-0000-000000000001";

describe("toAssetListParams", () => {
  test("an empty URL asks for the inventory by key", () => {
    expect(toAssetListParams(loadAssetFilterParams(""))).toEqual({
      page: 1,
      amount: 25,
      inventory: true,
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
      page: 1,
      amount: 25,
      search: "vault",
      inventory: true,
      category: "INFORMATION",
      status: "ACTIVE",
      sortBy: "name",
      sortDirection: "asc",
    });
  });

  test("the inventory tab sends no review state, the finds tab no inventory filter", () => {
    const inventory = toAssetListParams(
      loadAssetFilterParams("?source=AZURE&discoveryStatus=IGNORED&resourceType=AZURE_KEY_VAULT")
    );
    expect(inventory).toMatchObject({
      inventory: true,
      source: "AZURE",
      resourceType: "AZURE_KEY_VAULT",
    });
    expect(inventory).not.toContainKey("discoveryStatus");

    const finds = toAssetListParams(
      loadAssetFilterParams("?tab=new&source=GITHUB&category=SOFTWARE&status=ACTIVE")
    );
    expect(finds).toMatchObject({ source: "GITHUB", discoveryStatus: "NEW" });
    expect(finds).not.toContainKeys(["inventory", "category", "status"]);
  });

  test("the inventory sends the owner by user id; the finds tab and a value that is no id never", () => {
    expect(toAssetListParams(loadAssetFilterParams(`?owner=${SEEDED_ID}`))).toMatchObject({
      inventory: true,
      ownerId: SEEDED_ID,
    });
    expect(toAssetListParams(loadAssetFilterParams("?owner=CISO"))).not.toContainKey("ownerId");
    expect(
      toAssetListParams(loadAssetFilterParams(`?tab=new&owner=${SEEDED_ID}`))
    ).not.toContainKey("ownerId");
  });

  test("the finds tab shows new finds unless another review state is chosen", () => {
    expect(
      toAssetListParams(loadAssetFilterParams("?tab=new&discoveryStatus=LINKED"))
    ).toMatchObject({ discoveryStatus: "LINKED" });
    expect(
      toAssetListParams(loadAssetFilterParams("?tab=new&source=AWS&discoveryStatus=OLD"))
    ).toMatchObject({ discoveryStatus: "NEW" });
    expect(
      toAssetListParams(loadAssetFilterParams("?tab=new&source=AWS&resourceType=VM"))
    ).not.toContainKeys(["source", "resourceType"]);
  });

  test("the finds tab sends the missing filter both ways; the inventory tab never", () => {
    expect(toAssetListParams(loadAssetFilterParams("?tab=new&missing=true"))).toMatchObject({
      discoveryStatus: "NEW",
      missing: true,
    });
    expect(toAssetListParams(loadAssetFilterParams("?tab=new&missing=false"))).toMatchObject({
      missing: false,
    });
    expect(toAssetListParams(loadAssetFilterParams("?tab=new"))).not.toContainKey("missing");
    expect(toAssetListParams(loadAssetFilterParams("?missing=true"))).not.toContainKey("missing");
  });

  test("an unknown filter or sort value falls back to the default", () => {
    expect(
      toAssetListParams(
        loadAssetFilterParams("?category=CAR&status=gone&sortBy=weight&sortDirection=up&search=%20")
      )
    ).toEqual({ page: 1, amount: 25, inventory: true, sortBy: "key", sortDirection: "asc" });
  });

  test("sends the page and the page size, kept within what the server accepts", () => {
    expect(toAssetListParams(loadAssetFilterParams("?page=3&amount=50"))).toMatchObject({
      page: 3,
      amount: 50,
    });
    expect(toAssetListParams(loadAssetFilterParams("?page=0&amount=500"))).toMatchObject({
      page: 1,
      amount: 50,
    });
  });

  test("the prefetch key and the hook key agree", () => {
    const fromServer = toAssetListParams(loadAssetFilterParams("?search=vault"));
    const fromClient = toAssetListParams(
      loadAssetFilterParams("?search=vault&sortBy=key&sortDirection=asc")
    );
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

  test("sends the asset filter as assetId", () => {
    const filters = loadRiskFilterParams(`?asset=${ASSET_ID}&status=OPEN&treatment=REDUCTION`);
    expect(toRiskListParams(filters)).toEqual({
      status: "OPEN",
      treatment: "REDUCTION",
      assetId: ASSET_ID,
      sortBy: "score",
      sortDirection: "desc",
    });
    expect(RISK_KEYS.list(toRiskListParams(filters))).toEqual(
      RISK_KEYS.list(
        toRiskListParams(loadRiskFilterParams(`?treatment=REDUCTION&status=OPEN&asset=${ASSET_ID}`))
      )
    );
  });

  test("sends the control filter as controlId and drops one that is not a UUID", () => {
    expect(toRiskListParams(loadRiskFilterParams(`?control=${SEEDED_ID}`))).toEqual({
      controlId: SEEDED_ID,
      sortBy: "score",
      sortDirection: "desc",
    });
    expect(toRiskListParams(loadRiskFilterParams("?control=KCTL-01"))).toEqual({
      sortBy: "score",
      sortDirection: "desc",
    });
  });

  test("sends the owner filter as ownerId and drops a role name or other non-UUID", () => {
    expect(toRiskListParams(loadRiskFilterParams(`?owner=${SEEDED_ID}`))).toEqual({
      ownerId: SEEDED_ID,
      sortBy: "score",
      sortDirection: "desc",
    });
    expect(toRiskListParams(loadRiskFilterParams("?owner=CISO"))).toEqual({
      sortBy: "score",
      sortDirection: "desc",
    });
  });

  test("the owner role is no longer a sort", () => {
    expect(toRiskListParams(loadRiskFilterParams("?sortBy=ownerRole")).sortBy).toBe("score");
  });
});

describe("toPolicyListParams", () => {
  test("an empty URL asks for key order without filters", () => {
    expect(toPolicyListParams(loadPolicyFilterParams(""))).toEqual({
      sortBy: "key",
      sortDirection: "asc",
    });
  });

  test("trims the search and drops a stale sort", () => {
    expect(
      toPolicyListParams(loadPolicyFilterParams("?search=%20access%20&sortBy=status"))
    ).toEqual({ search: "access", sortBy: "key", sortDirection: "asc" });
  });

  test("sends the owner filter as ownerId and drops a role name or other non-UUID", () => {
    expect(toPolicyListParams(loadPolicyFilterParams(`?owner=${SEEDED_ID}`))).toEqual({
      ownerId: SEEDED_ID,
      sortBy: "key",
      sortDirection: "asc",
    });
    expect(toPolicyListParams(loadPolicyFilterParams("?owner=CISO"))).toEqual({
      sortBy: "key",
      sortDirection: "asc",
    });
  });
});

describe("risk approval filter", () => {
  test("sends a known approval and drops an unknown one", () => {
    expect(toRiskListParams(loadRiskFilterParams("?approval=APPROVED")).approval).toBe("APPROVED");
    expect(toRiskListParams(loadRiskFilterParams("?approval=DRAFT")).approval).toBe("DRAFT");
    expect(toRiskListParams(loadRiskFilterParams("?approval=IN_REVIEW")).approval).toBe(
      "IN_REVIEW"
    );
    expect(toRiskListParams(loadRiskFilterParams("?approval=SIGNED"))).toEqual({
      sortBy: "score",
      sortDirection: "desc",
    });
  });
});

describe("risk review filter", () => {
  test("the overdue filter in the URL asks for the risks due for review", () => {
    expect(toRiskListParams(loadRiskFilterParams("?reviewOverdue=true"))).toEqual({
      reviewOverdue: true,
      sortBy: "score",
      sortDirection: "desc",
    });
  });

  test("the on-schedule filter asks for the others, and no filter sends nothing", () => {
    expect(toRiskListParams(loadRiskFilterParams("?reviewOverdue=false")).reviewOverdue).toBe(
      false
    );
    expect(toRiskListParams(loadRiskFilterParams("")).reviewOverdue).toBeUndefined();
    expect(toRiskListParams(loadRiskFilterParams("?reviewOverdue=soon"))).toEqual({
      sortBy: "score",
      sortDirection: "desc",
    });
  });

  test("the register sorts by the next review day", () => {
    const filters = loadRiskFilterParams("?sortBy=nextReviewOn&sortDirection=asc");
    expect(toRiskListParams(filters)).toEqual({ sortBy: "nextReviewOn", sortDirection: "asc" });
  });
});

describe("item ids in the URL", () => {
  test("an asset filter that is a UUID is kept", () => {
    const filters = loadRiskFilterParams(`?asset=${SEEDED_ID}`);
    expect(filters.asset).toBe(SEEDED_ID);
    expect(toRiskListParams(filters).assetId).toBe(SEEDED_ID);
  });

  test("a value that is not a UUID is dropped, so the list still loads", () => {
    const filters = loadRiskFilterParams("?asset=foo&status=OPEN");
    expect(filters.asset).toBeNull();
    expect(toRiskListParams(filters)).toEqual({
      status: "OPEN",
      sortBy: "score",
      sortDirection: "desc",
    });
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
    const base = { page: 1, amount: 25, sortBy: "key", sortDirection: "asc" } as const;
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
    expect(assetListParamsSchema.safeParse({ ...base, key: "KAST-03" }).success).toBe(true);
  });

  test("the asset list query refuses a page size over the server's maximum", () => {
    const base = { page: 1, sortBy: "key", sortDirection: "asc" } as const;
    expect(assetListParamsSchema.safeParse({ ...base, amount: 50 }).success).toBe(true);
    expect(assetListParamsSchema.safeParse({ ...base, amount: 51 }).success).toBe(false);
    expect(assetListParamsSchema.safeParse({ ...base, page: 0, amount: 25 }).success).toBe(false);
  });
});
