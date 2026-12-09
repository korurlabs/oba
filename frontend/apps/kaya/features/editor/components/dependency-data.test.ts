import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import type { Dependency, DependencyResponse } from "@/features/links/schemas";
import en from "@/locales/en.json";

import {
  isSkillPart,
  namesText,
  partGate,
  sharedPartWarning,
  sharingSkills,
} from "./dependency-data";

// The real English messages, so each text is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "editor.sharedPart" });

const PART = ".agents/skills/kazan/workflows/sprint.md";

function used(path: string, relation: Dependency["relation"] = "SKILL_PART"): Dependency {
  return { path, kind: "SKILL", relation, status: "FOUND", versionId: "v-1" };
}

function response(usedBy: Dependency[]): DependencyResponse {
  return { path: PART, kind: "WORKFLOW", linksTo: [], usedBy };
}

describe("shared parts", () => {
  test("two or more skills made of the part share it, named in order", () => {
    const shared = response([
      used(".agents/skills/kazan/SKILL.md"),
      used(".agents/skills/kagi/SKILL.md"),
      used("docs/a.md", "MARKDOWN_LINK"),
    ]);
    expect(sharingSkills(shared)).toEqual(["kagi", "kazan"]);
  });

  test("a part of one skill only is not shared", () => {
    expect(sharingSkills(response([used(".agents/skills/kazan/SKILL.md")]))).toBeNull();
    expect(sharingSkills(undefined)).toBeNull();
  });

  /** namesText joins skill names into a sentence, with commas and a final and. */
  test("skill names read as a sentence", () => {
    expect(namesText(t, ["kagi"])).toBe("kagi");
    expect(namesText(t, ["kagi", "kazan"])).toBe("kagi and kazan");
    expect(namesText(t, ["a", "b", "c"])).toBe("a, b and c");
  });

  test("only a file of a skill directory other than SKILL.md is a part", () => {
    expect(isSkillPart(PART)).toBe(true);
    expect(isSkillPart(".claude/skills/kazan/scripts/run.sh")).toBe(true);
    expect(isSkillPart(".agents/skills/kazan/SKILL.md")).toBe(false);
    expect(isSkillPart(".agents/rules/a.md")).toBe(false);
  });
});

describe("partGate", () => {
  const shared = response([
    used(".agents/skills/kazan/SKILL.md"),
    used(".agents/skills/kagi/SKILL.md"),
  ]);

  test("a file that is no part opens at once, without waiting for its links", () => {
    expect(partGate({ path: "AGENTS.md", dependencies: undefined, failed: false })).toEqual({
      kind: "OPEN",
    });
  });

  test("a shared part asks first with the skills' names", () => {
    expect(partGate({ path: PART, dependencies: shared, failed: false })).toEqual({
      kind: "ASK",
      skills: ["kagi", "kazan"],
    });
  });

  test("a part waits for its sharers, and asks without names when they cannot be read", () => {
    expect(partGate({ path: PART, dependencies: undefined, failed: false }).kind).toBe("LOADING");
    expect(partGate({ path: PART, dependencies: undefined, failed: true })).toEqual({
      kind: "ASK",
      skills: null,
    });
  });

  test("a part of one skill opens at once", () => {
    const own = response([used(".agents/skills/kazan/SKILL.md")]);
    expect(partGate({ path: PART, dependencies: own, failed: false }).kind).toBe("OPEN");
  });
});

describe("sharedPartWarning", () => {
  /** sharedPartWarning asks nothing before a save of a file that is no shared part. */
  test("a file that is no shared part saves without a question", () => {
    expect(sharedPartWarning(t, { kind: "OPEN" })).toBeNull();
  });

  /** sharedPartWarning names the skills that a save of a shared part changes. */
  test("a save of a shared part asks with the skills' names", () => {
    expect(sharedPartWarning(t, { kind: "ASK", skills: ["kagi", "kazan"] })).toBe(
      "The skills kagi and kazan share this part. A save changes all of them."
    );
  });

  /** sharedPartWarning still asks while the sharing skills load or when they cannot be read. */
  test("a save asks without names while the sharers load or when they cannot be read", () => {
    expect(sharedPartWarning(t, { kind: "LOADING" })).toContain("still reading");
    expect(sharedPartWarning(t, { kind: "ASK", skills: null })).toContain("could not read");
  });
});

describe("relation labels", () => {
  /** Every link relation has a label in the Links to list and in the Used by list. */
  test("every relation has a label on both sides", () => {
    for (const relation of ["MARKDOWN_LINK", "RULE_CONVENTION", "SKILL_PART"] as const) {
      expect(en.editor.links.linksToRelation[relation]).toBeTruthy();
      expect(en.editor.links.usedByRelation[relation]).toBeTruthy();
    }
  });
});
