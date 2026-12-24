import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import { checksText, DEFAULT_PANEL, panelOf, PANELS } from "./document-panels-data";

// The real English messages, so each text is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "editor.checks" });
const tp = createTranslator({ locale: "en", messages, namespace: "editor.panels" });

describe("document panels", () => {
  /** The panel tabs read Links, History and Checks in that order, and Links opens first. */
  test("the tabs are Links, History and Checks, Links by default", () => {
    expect(PANELS.map((panel) => tp(panel))).toEqual(["Links", "History", "Checks"]);
    expect(DEFAULT_PANEL).toBe("links");
  });

  test("a tab value maps to its panel; an unknown one to none", () => {
    expect(panelOf("history")).toBe("history");
    expect(panelOf("checks")).toBe("checks");
    expect(panelOf("comments")).toBeNull();
  });
});

describe("checksText", () => {
  /** checksText tells the author that a draft without violations may be submitted. */
  test("an empty list means the draft may be submitted", () => {
    expect(checksText(t, [])).toBe("Your change breaks no rule, so it may be submitted.");
  });

  /** checksText counts the violations, in the singular for one. */
  test("violations are counted", () => {
    const violation = { rule: "PATH_NOT_ALLOWED", path: "x.md", message: "Not allowed." };
    expect(checksText(t, [violation])).toContain("breaks a rule");
    expect(checksText(t, [violation, violation])).toContain("breaks 2 rules");
  });

  /** checksText says only the viewer's own open change is checked when there is no list. */
  test("no list means the server did not check the draft", () => {
    expect(checksText(t, null)).toBe("The Agents app checks only your own open change.");
  });
});
