import { describe, expect, test } from "bun:test";

import { ruleTabOf } from "./scope-files";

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
