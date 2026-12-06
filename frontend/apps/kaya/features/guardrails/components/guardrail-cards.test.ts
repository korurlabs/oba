import { describe, expect, test } from "bun:test";

import type { ScopeFile } from "@/features/scope/components/scope-files";

import type { GuardrailListResponse } from "../schemas";
import {
  cardPatterns,
  cardTitle,
  cardsOfType,
  filterGuardrailCards,
  guardrailCards,
  type GuardrailCardData,
} from "./guardrail-cards";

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

function parsed(overrides: Partial<GuardrailListResponse>): GuardrailListResponse {
  return {
    id: "g-1",
    versionId: "v-1",
    path: "no-push.md",
    name: "no-push",
    category: "SECURITY",
    description: null,
    type: "PERMISSION",
    guardType: "COMMAND",
    decision: "DENY",
    patterns: ["git push *"],
    event: null,
    matcher: null,
    script: null,
    providers: [],
    sizeBytes: 10,
    ...overrides,
  };
}

const PUSH = ".agents/rules/guardrails/no-push.md";
const HOOK = ".agents/rules/guardrails/attribution.md";

describe("guardrailCards", () => {
  test("joins a file with the parsed guardrail of its own version and path, in the files' order", () => {
    const cards = guardrailCards(
      [file(HOOK), file(PUSH)],
      [parsed({}), parsed({ id: "g-other", versionId: "v-2", path: "attribution.md" })]
    );
    expect(cards.map((card: GuardrailCardData) => card.file.path)).toEqual([HOOK, PUSH]);
    expect(cards[0]?.guardrail).toBeNull();
    expect(cards[1]?.guardrail?.id).toBe("g-1");
  });

  test("a file not parsed yet is titled by its file name", () => {
    expect(cardTitle({ file: file(HOOK), guardrail: null })).toBe("attribution");
  });
});

describe("cardPatterns", () => {
  test("shows at most 5 patterns and counts the rest", () => {
    expect(cardPatterns(["a", "b"])).toEqual({ shown: ["a", "b"], more: 0 });
    expect(cardPatterns(["a", "b", "c", "d", "e", "f", "g"])).toEqual({
      shown: ["a", "b", "c", "d", "e"],
      more: 2,
    });
  });
});

describe("cardsOfType and filterGuardrailCards", () => {
  const cards = guardrailCards(
    [file(PUSH), file(HOOK), file(".agents/rules/guardrails/draft.md")],
    [
      parsed({}),
      parsed({
        id: "g-2",
        path: "attribution.md",
        name: "attribution",
        type: "HOOK",
        guardType: null,
        decision: null,
        patterns: [],
        event: "PRE_TOOL_USE",
        matcher: "Bash",
        script: "pre-bash-attribution.sh",
      }),
    ]
  );
  const DRAFT = ".agents/rules/guardrails/draft.md";
  const ofType = (type: "PERMISSION" | "HOOK") =>
    cardsOfType(cards, type).map((card: GuardrailCardData) => card.file.path);
  const searched = (search: string) =>
    filterGuardrailCards(cards, search).map((card: GuardrailCardData) => card.file.path);

  test("a type keeps its guardrails and every file not parsed yet", () => {
    expect(ofType("PERMISSION")).toEqual([PUSH, DRAFT]);
    expect(ofType("HOOK")).toEqual([HOOK, DRAFT]);
  });

  test("the search matches a pattern, matcher or script, ignoring case", () => {
    expect(searched("")).toHaveLength(3);
    expect(searched("GIT PUSH")).toEqual([PUSH]);
    expect(searched("bash")).toEqual([HOOK]);
    expect(searched("draft")).toEqual([DRAFT]);
  });
});
