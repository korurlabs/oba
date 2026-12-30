import { describe, expect, test } from "bun:test";
import { createTranslator } from "next-intl";

import type { ScopeFile } from "@/features/scope/components/scope-files";
import { LOCALE, messages } from "@/lib/i18n/messages";

import {
  guardrailDetailHref,
  guardrailNewHref,
  guardrailSavedHref,
  guardrailsListHref,
  guardrailsSection,
  guardrailTypeOfSegment,
} from "./guardrail-links";

// The real English messages, so each text is checked as a reader sees it.
const t = createTranslator({ locale: LOCALE, messages, namespace: "guardrails" });

const CURRENT = new URLSearchParams("scope=pack%3Ap-1&inherited=true&panel=links&tab=hooks");
const KEPT = "scope=pack%3Ap-1&inherited=true";
const NO_PUSH = ".agents/rules/guardrails/no-push.md";

function file(path: string): ScopeFile {
  return {
    path,
    mode: "FILE",
    sha256: null,
    size: null,
    target: null,
    alwaysOn: null,
    versionId: "v-1",
    ownerId: "p-1",
  };
}

describe("guardrail links", () => {
  test("a segment names a type: permissions or hooks, nothing else", () => {
    expect(guardrailTypeOfSegment("permissions")).toBe("PERMISSION");
    expect(guardrailTypeOfSegment("hooks")).toBe("HOOK");
    expect(guardrailTypeOfSegment("PERMISSION")).toBeNull();
    expect(guardrailTypeOfSegment("guardrails")).toBeNull();
    expect(guardrailTypeOfSegment("")).toBeNull();
  });

  test("the list, detail and new pages sit below the type and keep only the scope, release and inherited setting", () => {
    expect(guardrailsListHref("PERMISSION", CURRENT)).toBe(`/guardrails/permissions?${KEPT}`);
    expect(guardrailsListHref("HOOK", CURRENT)).toBe(`/guardrails/hooks?${KEPT}`);
    expect(guardrailDetailHref("PERMISSION", NO_PUSH, CURRENT)).toBe(
      `/guardrails/permissions/.agents%2Frules%2Fguardrails%2Fno-push.md?${KEPT}`
    );
    expect(guardrailDetailHref("HOOK", NO_PUSH, new URLSearchParams())).toBe(
      "/guardrails/hooks/.agents%2Frules%2Fguardrails%2Fno-push.md"
    );
    expect(guardrailNewHref("HOOK", new URLSearchParams())).toBe("/guardrails/hooks/new");
  });

  test("a save that keeps the file a guardrail stays on its type, one that moves it goes to Rules", () => {
    expect(guardrailSavedHref("HOOK", NO_PUSH, CURRENT)).toBe(
      guardrailDetailHref("HOOK", NO_PUSH, CURRENT)
    );
    expect(guardrailSavedHref("PERMISSION", ".agents/rules/no-push.md", CURRENT)).toBe(
      `/rules/rules/.agents%2Frules%2Fno-push.md?${KEPT}`
    );
  });

  /** A type's section lists only guardrails, links back to its page and adds none in a mount. */
  test("a type's section lists only guardrails, links back to its page and adds none in a mounted pack", () => {
    const files = [file(".agents/rules/00-core.md"), file(NO_PUSH)];
    const permissions = guardrailsSection(t, "PERMISSION");
    const hooks = guardrailsSection(t, "HOOK");
    expect(permissions.files(files).map((entry: ScopeFile) => entry.path)).toEqual([NO_PUSH]);
    expect(permissions.title).toBe("Permissions");
    expect(permissions.back).toBe("Back to Permissions");
    expect(permissions.listHref(CURRENT)).toBe(`/guardrails/permissions?${KEPT}`);
    expect(hooks.title).toBe("Hooks");
    expect(hooks.back).toBe("Back to Hooks");
    expect(hooks.detailHref(NO_PUSH, new URLSearchParams())).toBe(
      "/guardrails/hooks/.agents%2Frules%2Fguardrails%2Fno-push.md"
    );
    expect(permissions.newStart(null)).toEqual({
      path: ".agents/rules/guardrails/",
      executable: false,
    });
    expect(permissions.newStart({ name: "kagi", mountPaths: ["projects/kagi"] })).toBeNull();
  });
});
