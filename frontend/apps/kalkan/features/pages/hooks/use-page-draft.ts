"use client";

import { useState } from "react";
import type { KalkanLocale, PageDetail } from "../schemas";

/** The text of a page in one language. */
export type PageText = { title: string; body: string };

/** Changes to one language of a page that are not saved yet. */
export type PageDraft = PageText & {
  locale: KalkanLocale;
  /** The version the change started from. A save is checked against it. */
  version: number;
};

/** The stored text of a language; empty for a language the page does not have. */
export function storedText(page: PageDetail, locale: KalkanLocale): PageText {
  const stored = page.translations.find((translation) => translation.locale === locale);
  return { title: stored?.title ?? "", body: stored?.body ?? "" };
}

/**
 * The draft after a change, or null when the text is the stored one again. The
 * first change fixes the version: the page may refresh in the background while
 * someone types, and a save against the refreshed version would silently
 * overwrite what the other person wrote.
 */
export function changeDraft(
  draft: PageDraft | null,
  page: PageDetail,
  locale: KalkanLocale,
  change: Partial<PageText>
): PageDraft | null {
  const stored = storedText(page, locale);
  const current = draft?.locale === locale ? draft : { ...stored, locale, version: page.version };
  const next = { ...current, ...change };
  const isStored = next.title === stored.title && next.body === stored.body;
  return isStored && next.version === page.version ? null : next;
}

/** The unsaved text of the page in view, in the language in view. */
export function usePageDraft(page: PageDetail, locale: KalkanLocale | undefined) {
  const [draft, setDraft] = useState<PageDraft | null>(null);
  const own = draft !== null && draft.locale === locale ? draft : null;

  return {
    draft: own,
    text: own ?? (locale ? storedText(page, locale) : { title: "", body: "" }),
    // Both the title and the editor can report in one go, so each change builds on the last.
    change: (change: Partial<PageText>) => {
      if (locale) setDraft((current) => changeDraft(current, page, locale, change));
    },
    discard: () => setDraft(null),
  };
}
