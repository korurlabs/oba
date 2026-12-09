import { describe, expect, test } from "bun:test";
import { createTranslator } from "next-intl";

import type { ScopeFile } from "@/features/scope/components/scope-files";
import { LOCALE, messages } from "@/lib/i18n/messages";

import type { GuardrailListResponse } from "../schemas";
import {
  filterHookGuardrailRows,
  hookGuardrailRows,
  scriptsNoHookRuns,
  type HookGuardrailRow,
} from "./hook-guardrail-rows";

// The real English messages, so each text is checked as a reader sees it.
const t = createTranslator({ locale: LOCALE, messages, namespace: "guardrails" });

function file(path: string, versionId = "v-1"): ScopeFile {
  return {
    path,
    mode: "FILE",
    sha256: null,
    size: null,
    target: null,
    alwaysOn: null,
    versionId,
    ownerId: "p-1",
  };
}

function hook(name: string, overrides: Partial<GuardrailListResponse> = {}): GuardrailListResponse {
  return {
    id: `g-${name}`,
    versionId: "v-1",
    path: `${name}.md`,
    name,
    category: "SECURITY",
    description: null,
    type: "HOOK",
    guardType: null,
    decision: null,
    patterns: [],
    event: "PRE_TOOL_USE",
    matcher: "Bash",
    script: `${name}.sh`,
    providers: ["CLAUDE_CODE", "CODEX"],
    sizeBytes: 10,
    ...overrides,
  };
}

const guard = (name: string, versionId = "v-1") =>
  file(`.agents/rules/guardrails/${name}.md`, versionId);

describe("hookGuardrailRows", () => {
  /** The Hooks tab lists one row per hook guardrail, in session order, then by path. */
  test("one row per hook guardrail of the scope, in session order, then by path", () => {
    const rows = hookGuardrailRows(
      t,
      [guard("b-bash"), guard("a-bash"), guard("end"), guard("start"), guard("deny")],
      [
        hook("b-bash"),
        hook("a-bash"),
        hook("end", { event: "SESSION_END", matcher: null }),
        hook("start", { event: "SESSION_START", matcher: null, providers: ["CLAUDE_CODE"] }),
        hook("deny", { type: "PERMISSION", event: null, script: null, providers: [] }),
      ]
    );
    expect(rows.map((row: HookGuardrailRow) => row.path)).toEqual([
      ".agents/rules/guardrails/start.md",
      ".agents/rules/guardrails/a-bash.md",
      ".agents/rules/guardrails/b-bash.md",
      ".agents/rules/guardrails/end.md",
    ]);
    expect(rows[0]).toMatchObject({
      technicalName: "SessionStart",
      sentence: "When a session starts",
      script: "start.sh",
      scriptPath: ".agents/hooks/start.sh",
      providers: "Claude Code only",
    });
    expect(rows[1]?.technicalName).toBe("PreToolUse: Bash");
  });

  /** A hook guardrail of another version than the scope's file never shows a row. */
  test("a guardrail of another version than the scope's file is left out", () => {
    expect(hookGuardrailRows(t, [guard("x", "v-1")], [hook("x", { versionId: "v-0" })])).toEqual(
      []
    );
  });
});

describe("filterHookGuardrailRows", () => {
  const rows = hookGuardrailRows(
    t,
    [guard("attribution"), guard("greet")],
    [
      hook("attribution"),
      hook("greet", { event: "SESSION_START", matcher: null, providers: ["CLAUDE_CODE"] }),
    ]
  );
  const paths = (search: string) =>
    filterHookGuardrailRows(rows, search).map((row: HookGuardrailRow) => row.script);

  test("matches each of the four cells and the path, ignoring case", () => {
    expect(paths("")).toEqual(["greet.sh", "attribution.sh"]);
    expect(paths("pretooluse")).toEqual(["attribution.sh"]);
    expect(paths("shell command")).toEqual(["attribution.sh"]);
    expect(paths("GREET.SH")).toEqual(["greet.sh"]);
    expect(paths("only")).toEqual(["greet.sh"]);
    expect(paths("guardrails/attribution")).toEqual(["attribution.sh"]);
    expect(paths("nothing")).toEqual([]);
  });
});

describe("scriptsNoHookRuns", () => {
  /** Hook scripts that no hook guardrail runs are listed apart, in path order. */
  test("the hook scripts no row names, in path order", () => {
    const files = [file(".agents/hooks/a.sh"), file(".agents/hooks/b.sh"), guard("a")];
    const rows = hookGuardrailRows(t, files, [hook("a")]);
    expect(scriptsNoHookRuns(files, rows).map((entry: ScopeFile) => entry.path)).toEqual([
      ".agents/hooks/b.sh",
    ]);
    expect(scriptsNoHookRuns(files, []).map((entry: ScopeFile) => entry.path)).toEqual([
      ".agents/hooks/a.sh",
      ".agents/hooks/b.sh",
    ]);
  });
});
