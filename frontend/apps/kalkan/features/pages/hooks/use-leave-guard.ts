"use client";

import { useEffect } from "react";
import { guardLanguageSwitch } from "@oba/shared/libs/i18n/language-switch-guard";

/** Asks the browser to confirm a reload or a closed tab. */
function guardUnload(event: BeforeUnloadEvent): void {
  event.preventDefault();
}

/** Whether a click on a link replaces the page in this tab. */
export function leavesPage(
  event: Pick<MouseEvent, "button" | "metaKey" | "ctrlKey" | "shiftKey" | "altKey">,
  link: Pick<HTMLAnchorElement, "target">
): boolean {
  const opensElsewhere =
    event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey;
  return !opensElsewhere && (link.target === "" || link.target === "_self");
}

/**
 * Asks before a link, a reload, a closed tab or another interface language drops
 * unsaved text. The click is
 * caught on the document before the app's links see it, so the menu, the
 * breadcrumb and the top bar are covered without knowing about the draft. The
 * browser's Back button cannot be held back this way.
 */
export function useLeaveGuard(active: boolean, question: string): void {
  useEffect(() => {
    if (!active) return;
    const guardClick = (event: MouseEvent) => {
      const link = event.target instanceof Element ? event.target.closest("a[href]") : null;
      if (!(link instanceof HTMLAnchorElement) || !leavesPage(event, link)) return;
      // A link in the text being edited opens in its own tab.
      if (link.isContentEditable || window.confirm(question)) return;
      event.preventDefault();
      event.stopPropagation();
    };
    window.addEventListener("beforeunload", guardUnload);
    document.addEventListener("click", guardClick, true);
    const releaseLanguage = guardLanguageSwitch(() => window.confirm(question));
    return () => {
      window.removeEventListener("beforeunload", guardUnload);
      document.removeEventListener("click", guardClick, true);
      releaseLanguage();
    };
  }, [active, question]);
}
