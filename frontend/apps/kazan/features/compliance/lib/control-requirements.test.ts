import { describe, expect, test } from "bun:test";
import type { RequirementListResponse } from "../schemas";
import { requirementsByControl } from "./control-requirements";

function requirement(code: string, title: string, controlIds: string[]): RequirementListResponse {
  return {
    id: `r-${code}`,
    code,
    title,
    controls: controlIds.map((id) => ({ id, key: id.toUpperCase(), name: id, outcome: "PASS" })),
  } as unknown as RequirementListResponse;
}

describe("requirementsByControl", () => {
  test("lists each control's requirements in the order of the requirement list", () => {
    const map = requirementsByControl([
      requirement("A.5.17", "Authentication information", ["c1"]),
      requirement("A.8.5", "Secure authentication", ["c1", "c2"]),
      requirement("A.8.13", "Information backup", ["c2"]),
    ]);
    expect(map.get("c1")?.map((ref) => ref.code)).toEqual(["A.5.17", "A.8.5"]);
    expect(map.get("c2")).toEqual([
      { id: "r-A.8.5", code: "A.8.5", title: "Secure authentication" },
      { id: "r-A.8.13", code: "A.8.13", title: "Information backup" },
    ]);
  });

  test("a control no requirement lists is absent", () => {
    const map = requirementsByControl([requirement("A.5.1", "Policies", [])]);
    expect(map.size).toBe(0);
    expect(map.get("c84")).toBeUndefined();
  });
});
