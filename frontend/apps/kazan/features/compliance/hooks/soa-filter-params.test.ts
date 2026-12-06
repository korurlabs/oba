import { describe, expect, test } from "bun:test";
import { REQUIREMENT_KEYS } from "./query-keys";
import { loadSoaFilterParams, toRequirementListParams } from "./soa-filter-params";

describe("toRequirementListParams", () => {
  test("an empty URL asks for every ISO requirement in the standard's order", () => {
    const params = toRequirementListParams(loadSoaFilterParams(""));
    expect(params).toEqual({
      frameworkKey: "ISO27001:2022",
      sortBy: "sortOrder",
      sortDirection: "asc",
    });
  });

  test("sends the search trimmed and the applicable filter as a boolean", () => {
    expect(
      toRequirementListParams(loadSoaFilterParams("?search=%20backup%20&applicable=no"))
    ).toEqual({
      frameworkKey: "ISO27001:2022",
      search: "backup",
      applicable: false,
      sortBy: "sortOrder",
      sortDirection: "asc",
    });
    expect(toRequirementListParams(loadSoaFilterParams("?applicable=yes")).applicable).toBe(true);
  });

  test("an unknown sort or filter value falls back to the default", () => {
    const params = toRequirementListParams(
      loadSoaFilterParams("?sortBy=weight&sortDirection=up&applicable=maybe&search=%20")
    );
    expect(params).toEqual({
      frameworkKey: "ISO27001:2022",
      sortBy: "sortOrder",
      sortDirection: "asc",
    });
  });

  test("takes the title sort from the URL", () => {
    const params = toRequirementListParams(loadSoaFilterParams("?sortBy=title&sortDirection=desc"));
    expect(params.sortBy).toBe("title");
    expect(params.sortDirection).toBe("desc");
  });

  test("the prefetch key and the hook key agree on a missing filter", () => {
    expect(REQUIREMENT_KEYS.list(toRequirementListParams(loadSoaFilterParams("")))).toEqual(
      REQUIREMENT_KEYS.list(toRequirementListParams(loadSoaFilterParams("?search=%20")))
    );
    expect(REQUIREMENT_KEYS.list(toRequirementListParams(loadSoaFilterParams("")))).toEqual([
      "compliance-requirements",
      "list",
      { frameworkKey: "ISO27001:2022", sortBy: "sortOrder", sortDirection: "asc" },
    ]);
  });
});
