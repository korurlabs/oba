import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";

import appMessages from "@/locales/en.json";

import type { PlanHandoffResponse, PlanKind } from "../schemas";
import { PlanOutlineView } from "./plan-outline-view";

const section = (title: string) => `aria-label="${title}"`;

/** A static render inside the app's real English messages, as its provider gives them. */
function render(kind: PlanKind, content: string, handoffs: PlanHandoffResponse[] = []): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={appMessages} timeZone="UTC">
      <PlanOutlineView kind={kind} content={content} handoffs={handoffs} />
    </NextIntlClientProvider>
  );
}

const HANDOFF: PlanHandoffResponse = {
  path: "example-feature/backend/unit-1.md",
  status: "PARTIAL",
  unitNumber: 1,
  content: "# Handoff\n\n**Status:** PARTIAL\n",
};

// A decision record: numbered parts instead of the sections of a plan or a spec.
const DECISION_RECORD = [
  "# Part 1: Storage",
  "",
  "## 1.1 Context",
  "",
  "We keep **one** store for both readers.",
  "",
  "## 1.2 Decision",
  "",
  "1. Move the reader to `lib/store.ts`.",
  "2. Drop the cache.",
  "",
  "| Option | Chosen |",
  "|---|---|",
  "| One store | yes |",
].join("\n");

describe("PlanOutlineView leaves out what the plan does not have", () => {
  test("a session plan shows only its own sections", () => {
    const html = render("SESSION", "**Goal**: Ship it.\n\n**Steps**:\n1. Edit `a.ts`.\n");
    expect(html).toContain(section("Goal"));
    expect(html).toContain(section("Steps"));
    expect(html).not.toContain(section("Verification"));
    expect(html).not.toContain(section("Risks"));
    expect(html).not.toContain("Not in this plan");
    expect(html).not.toContain("shown in full");
  });

  test("a spec without handoffs shows no handoff section", () => {
    const html = render("SPEC", "## Summary\n\nPlans get an outline.\n");
    expect(html).toContain(section("Summary"));
    expect(html).toContain("Plans get an outline.");
    for (const title of [
      "User stories",
      "Implementation units",
      "Handoffs of the feature",
      "Assumptions to confirm",
    ]) {
      expect(html).not.toContain(section(title));
    }
    expect(html).not.toContain("No handoff of this feature yet");
  });

  test("a spec with handoffs lists them", () => {
    const html = render("SPEC", "## Summary\n\nPlans get an outline.\n", [HANDOFF]);
    expect(html).toContain(section("Handoffs of the feature"));
    expect(html).toContain(HANDOFF.path);
  });
});

describe("PlanOutlineView shows a plan of another shape in full", () => {
  test("a spec with none of the spec sections is shown formatted, with a note", () => {
    const html = render("SPEC", DECISION_RECORD);
    expect(html).toContain("This spec does not follow the spec format, so it is shown in full.");
    expect(html).not.toContain(section("Summary"));
    expect(html).toContain('role="heading"');
    expect(html).toContain("Part 1: Storage");
    expect(html).not.toContain("# Part 1");
    expect(html).toContain("<strong");
    expect(html).toContain("<ol");
    expect(html).toContain("<table");
    expect(html).toContain("lib/store.ts");
  });

  test("its feature's handoffs still show below it", () => {
    const html = render("SPEC", DECISION_RECORD, [HANDOFF]);
    expect(html).toContain("shown in full");
    expect(html).toContain(section("Handoffs of the feature"));
  });

  test("a session plan with none of the plan sections is shown in full", () => {
    const html = render("SESSION", "I looked at the code.\n\n- It works.\n");
    expect(html).toContain("This plan does not follow the plan format, so it is shown in full.");
    expect(html).toContain("I looked at the code.");
    expect(html).toContain("<li");
    expect(html).not.toContain(section("Goal"));
  });

  test("the full document shows text as text and hidden characters as markers", () => {
    const html = render("AGENT", "<script>x</script> Approve\u200B");
    expect(html).toContain("&lt;script&gt;x&lt;/script&gt; Approve⟨U+200B⟩");
    expect(html).not.toContain("<script>");
  });
});
