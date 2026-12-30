import { describe, expect, test } from "bun:test";

import { guardrailDetailResponseSchema, guardrailListResponseSchema } from ".";

const HOOK = {
  id: "g-1",
  versionId: "v-1",
  path: "attribution.md",
  name: "attribution",
  category: "SECURITY",
  description: null,
  type: "HOOK",
  guardType: null,
  decision: null,
  patterns: [],
  event: "PRE_TOOL_USE",
  matcher: "Bash",
  script: "pre-bash-attribution.sh",
  providers: ["CLAUDE_CODE", "CODEX"],
  sizeBytes: 300,
};

describe("guardrail list", () => {
  test("reads a hook with the providers that run it, and a permission with none", () => {
    expect(guardrailListResponseSchema.parse(HOOK).providers).toEqual(["CLAUDE_CODE", "CODEX"]);
    const permission = {
      ...HOOK,
      type: "PERMISSION",
      guardType: "COMMAND",
      decision: "DENY",
      patterns: ["git push *"],
      event: null,
      matcher: null,
      script: null,
      providers: [],
    };
    expect(guardrailListResponseSchema.parse(permission).providers).toEqual([]);
  });

  test("refuses a row without providers or with an unknown provider", () => {
    const withoutProviders: Partial<typeof HOOK> = { ...HOOK };
    delete withoutProviders.providers;
    expect(guardrailListResponseSchema.safeParse(withoutProviders).success).toBe(false);
    expect(guardrailListResponseSchema.safeParse({ ...HOOK, providers: null }).success).toBe(false);
    expect(guardrailListResponseSchema.safeParse({ ...HOOK, providers: ["VIM"] }).success).toBe(
      false
    );
  });

  test("the detail reads without providers, which only the list sends", () => {
    const detail: Partial<typeof HOOK> = { ...HOOK };
    delete detail.providers;
    const parsed = guardrailDetailResponseSchema.safeParse({
      ...detail,
      mappings: [],
      content: "---\ntype: HOOK\n---\n",
      createdAt: "2026-12-06T10:00:00Z",
      updatedAt: "2026-12-06T10:00:00Z",
    });
    expect(parsed.success).toBe(true);
  });
});
