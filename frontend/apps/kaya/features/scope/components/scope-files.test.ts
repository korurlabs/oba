import { describe, expect, test } from "bun:test";

import type { ReleaseDetailResponse } from "@/features/releases/schemas";
import type { VersionDetailResponse } from "@/features/versions/schemas";

import { filesForTab, isFileInForce, ruleTabOf, type ScopeFile } from "./scope-files";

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

describe("isFileInForce", () => {
  const GUARDRAIL = ".agents/rules/guardrails/no-push.md";
  const ADDED = ".agents/rules/guardrails/no-force.md";
  const edit = { target: { id: "p1" } };
  const version = {
    packId: "p1",
    files: [{ path: GUARDRAIL }],
  } as unknown as VersionDetailResponse;
  const release = {
    files: [{ path: GUARDRAIL, ownerId: "p1" }],
  } as unknown as ReleaseDetailResponse;

  test("without an open change every listed file is in force", () => {
    expect(isFileInForce(file(ADDED), { edit: null, release: null, version })).toBe(true);
  });

  test("a file of another pack than the change's is in force", () => {
    const other = { ...file(ADDED), ownerId: "p2" };
    expect(isFileInForce(other, { edit, release: null, version })).toBe(true);
  });

  test("a pack's file in force stays so while its change is open", () => {
    expect(isFileInForce(file(GUARDRAIL), { edit, release: null, version })).toBe(true);
    expect(isFileInForce(file(GUARDRAIL), { edit, release, version: null })).toBe(true);
  });

  test("a file only the open change holds is not in force", () => {
    expect(isFileInForce(file(ADDED), { edit, release: null, version })).toBe(false);
    expect(isFileInForce(file(ADDED), { edit, release, version: null })).toBe(false);
    expect(isFileInForce(file(ADDED), { edit, release: null, version: null })).toBe(false);
  });
});
