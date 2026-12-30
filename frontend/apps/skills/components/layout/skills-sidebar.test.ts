import { describe, expect, test } from "bun:test";
import { createTranslator } from "next-intl";

import { isNavItemActive, type SkyNavItem, type SkyNavSection } from "@oba/ui/sky/app-shell";

import { LOCALE, messages } from "@/lib/i18n/messages";

const { skillsChangesItem, skillsNavSections } = await import("./skills-sidebar");

// The real English messages, so each label is checked as a reader sees it.
const t = createTranslator({ locale: LOCALE, messages, namespace: "shell" });
const SECTIONS: readonly SkyNavSection[] = skillsNavSections(t);
const CHANGES_ITEM: SkyNavItem = skillsChangesItem(t);
const NAV_ITEMS: readonly SkyNavItem[] = SECTIONS.flatMap((section) => section.items);

function itemsOf(label: string): readonly SkyNavItem[] {
  return SECTIONS.find((section: SkyNavSection) => section.label === label)?.items ?? [];
}

describe("the menu", () => {
  /** The menu shows its sections and their items in this order, with the words a reader sees. */
  test("the sections are Activity, Configuration and Guardrails, each in its order", () => {
    expect(SECTIONS.map((section: SkyNavSection) => section.label)).toEqual([
      "Activity",
      "Configuration",
      "Guardrails",
    ]);
    expect(itemsOf("Activity").map((item: SkyNavItem) => item.label)).toEqual([
      "Machines",
      "Sessions",
      "Plans",
      "Runs",
      "Duties",
      "Lessons",
      "Claude accounts",
      "Repositories",
    ]);
    expect(itemsOf("Configuration").map((item: SkyNavItem) => item.label)).toEqual([
      "Packs",
      "Skills",
      "Rules",
      "Conventions",
      "Path mapping",
    ]);
    expect(itemsOf("Guardrails").map((item: SkyNavItem) => item.label)).toEqual([
      "Permissions",
      "Hooks",
    ]);
  });

  test("each item links its own page", () => {
    const hrefOf = (label: string) => NAV_ITEMS.find((item) => item.label === label)?.href;
    expect(hrefOf("Plans")).toBe("/plans");
    expect(hrefOf("Runs")).toBe("/runs");
    expect(hrefOf("Duties")).toBe("/duties");
    expect(hrefOf("Lessons")).toBe("/lessons");
    expect(hrefOf("Claude accounts")).toBe("/accounts");
    expect(hrefOf("Repositories")).toBe("/repositories");
    expect(hrefOf("Path mapping")).toBe("/path-mapping");
    expect(hrefOf("Permissions")).toBe("/guardrails/permissions");
    expect(hrefOf("Hooks")).toBe("/guardrails/hooks");
  });

  /** Changes sits apart in the footer, linking its own page, and not among the sections. */
  test("Changes is the only footer item", () => {
    expect(CHANGES_ITEM.label).toBe("Changes");
    expect(CHANGES_ITEM.href).toBe("/changes");
    expect(NAV_ITEMS.map((item) => item.label)).not.toContain("Changes");
  });

  test("the menu has no Allowlist, no Guardrails page and no Branch runs item", () => {
    const labels = NAV_ITEMS.map((item) => item.label);
    const hrefs = NAV_ITEMS.map((item) => item.href);
    expect(labels).not.toContain("Allowlist");
    expect(labels).not.toContain("Guardrails");
    expect(labels).not.toContain("Branch runs");
    expect(hrefs).not.toContain("/allowlist");
    expect(hrefs).not.toContain("/guardrails");
    expect(hrefs).not.toContain("/branch-runs");
  });

  test("Permissions and Hooks are active on their own detail and new pages only", () => {
    const [permissions, hooks] = itemsOf("Guardrails");
    if (permissions === undefined || hooks === undefined) throw new Error("missing items");
    const path = encodeURIComponent(".agents/rules/guardrails/protect-secrets.md");
    expect(isNavItemActive(`/guardrails/permissions/${path}`, permissions)).toBe(true);
    expect(isNavItemActive("/guardrails/permissions/new", permissions)).toBe(true);
    expect(isNavItemActive(`/guardrails/permissions/${path}`, hooks)).toBe(false);
    expect(isNavItemActive(`/guardrails/hooks/${path}`, hooks)).toBe(true);
    expect(isNavItemActive(`/guardrails/hooks/${path}`, permissions)).toBe(false);
  });

  test("Permissions and Hooks have icons of their own", () => {
    const [permissions, hooks] = itemsOf("Guardrails");
    expect(permissions?.icon).not.toBe(hooks?.icon);
  });
});
