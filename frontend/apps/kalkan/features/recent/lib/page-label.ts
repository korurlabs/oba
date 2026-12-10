import { findSectionRoot, pageTitle } from "@/features/pages/lib/page-tree";
import type { PageListItem } from "@/features/pages/schemas";

/**
 * The name of the space a root slug names: the title of its root page in the
 * page tree, else the slug itself, so a space the tree does not hold (still
 * loading, or out of the reader's sight) is still named.
 */
export function spaceLabel(
  pages: readonly PageListItem[],
  rootSlug: string,
  uiLocale: string
): string {
  const root = findSectionRoot(pages, rootSlug);
  return root ? pageTitle(root, uiLocale) : rootSlug;
}

/**
 * The name a listed page shows: its title, or, for a page without any
 * translation, the last slug of its path, so the row still names the page.
 */
export function listedPageTitle(page: { title: string | null; path: string }): string {
  if (page.title) return page.title;
  const segments = page.path.split("/").filter(Boolean);
  return segments.at(-1) ?? page.path;
}
