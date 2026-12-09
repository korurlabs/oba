import { describe, expect, test } from "bun:test";

import { filesForTab, ruleTabOf, type ScopeFile } from "./scope-files";

describe("ruleTabOf", () => {
  test("each folder gives its tab", () => {
    expect(ruleTabOf(".agents/rules/a.md")).toBe("rules");
    expect(ruleTabOf(".agents/roles/a.md")).toBe("roles");
    expect(ruleTabOf(".claude/agents/a.md")).toBe("subagents");
    expect(ruleTabOf(".agents/workflows/a.md")).toBe("workflows");
    expect(ruleTabOf(".agents/templates/a.md")).toBe("templates");
    expect(ruleTabOf(".agents/hooks/a.sh")).toBe("hooks");
  });

  test("a root, directory and mounted AGENTS.md give agents-md", () => {
    expect(ruleTabOf("AGENTS.md")).toBe("agents-md");
    expect(ruleTabOf(".agents/AGENTS.md")).toBe("agents-md");
    expect(ruleTabOf("projects/kagi/AGENTS.md")).toBe("agents-md");
  });

  test("a path no tab lists gives none", () => {
    expect(ruleTabOf("README.md")).toBeNull();
    expect(ruleTabOf(".agents/skills/a/SKILL.md")).toBeNull();
    expect(ruleTabOf(".claude/settings.json")).toBeNull();
  });
});

function file(path: string): ScopeFile {
  return {
    path,
    mode: "FILE",
    sha256: null,
    size: null,
    target: null,
    alwaysOn: null,
    versionId: "v1",
    ownerId: "p1",
  };
}

describe("filesForTab", () => {
  test("the Rules tab leaves out guardrails, which the Guardrails pages list", () => {
    const files = [file(".agents/rules/core.md"), file(".agents/rules/guardrails/no-push.md")];
    expect(filesForTab(files, "rules").map((entry: ScopeFile) => entry.path)).toEqual([
      ".agents/rules/core.md",
    ]);
  });

  test("a link to a guardrail still opens in the Rules tab", () => {
    expect(ruleTabOf(".agents/rules/guardrails/no-push.md")).toBe("rules");
  });
});
