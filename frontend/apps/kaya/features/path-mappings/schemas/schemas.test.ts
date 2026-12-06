import { describe, expect, test } from "bun:test";

import { pathMappingQueryRequestSchema, toolComparisonResponseSchema } from ".";
import { TOOL_COMPARISON_ROWS, withCounts } from "./tool-comparison.fixture";

describe("path mapping schemas", () => {
  test("every comparison row parses, with and without a count", () => {
    const parsed = toolComparisonResponseSchema.array().parse(TOOL_COMPARISON_ROWS);
    expect(parsed).toHaveLength(14);
    expect(parsed[0]?.tools.map((cell) => cell.tool)).toEqual([
      "CLAUDE_CODE",
      "CODEX",
      "CURSOR",
      "GEMINI_CLI",
    ]);
    expect(toolComparisonResponseSchema.parse(withCounts([3])[0]).count).toBe(3);
  });

  test("a delivery or kind the client does not know is refused", () => {
    const first = TOOL_COMPARISON_ROWS[0]!;
    const delivery = {
      ...first,
      tools: [{ ...first.tools[0]!, delivery: "LINKED" }],
    };
    expect(toolComparisonResponseSchema.safeParse(delivery).success).toBe(false);
    expect(toolComparisonResponseSchema.safeParse({ ...first, kind: "TEMPLATE" }).success).toBe(
      false
    );
  });

  test("the request takes no version and at most 20", () => {
    expect(pathMappingQueryRequestSchema.safeParse({ versionId: [] }).success).toBe(true);
    const many = Array.from({ length: 21 }, (_, index: number) => `v-${index}`);
    expect(pathMappingQueryRequestSchema.safeParse({ versionId: many }).success).toBe(false);
  });
});
