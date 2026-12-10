import type { useTranslations } from "next-intl";

import type { Violation } from "@/features/changes/schemas";

import type { EditorPanel } from "../hooks/use-editor-params";

/** The side panel a document opens with when the URL names none. */
export const DEFAULT_PANEL: EditorPanel = "links";

/** The side panels, in tab order; each tab's label is `editor.panels.<id>`. */
export const PANELS: readonly EditorPanel[] = ["links", "history", "checks"];

/** The panel a tab value opens; null for a value no tab has. */
export function panelOf(value: string): EditorPanel | null {
  return PANELS.find((panel: EditorPanel) => panel === value) ?? null;
}

/** The translator of the `editor.checks` messages, the words of {@link checksText}. */
export type ChecksTranslator = ReturnType<typeof useTranslations<"editor.checks">>;

/**
 * What the Checks panel says about the draft's violations: none means it
 * may be submitted; null means the server did not check it, which happens
 * only for a draft that is not the viewer's.
 */
export function checksText(
  t: ChecksTranslator,
  violations: readonly Violation[] | null | undefined
): string {
  if (violations == null) return t("unchecked");
  if (violations.length === 0) return t("clean");
  return t("violations", { count: violations.length });
}
