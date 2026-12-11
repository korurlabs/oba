import { spaceRoots } from "@/features/pages/lib/page-tree";
import type { PageListItem } from "@/features/pages/schemas";

/**
 * A space as the overview shows it: its root page and the number of live
 * pages under it, the root itself not counted.
 */
export type SectionCount = { root: PageListItem; pageCount: number };

/**
 * The page count of every space the user can see, in the order of the
 * sidebar, from the flat page tree. Pages are counted by walking the parent
 * links down from each root, so the count does not depend on how the server
 * fills `rootId`.
 */
export function sectionCounts(pages: readonly PageListItem[]): SectionCount[] {
  const childrenByParent = new Map<string, string[]>();
  for (const page of pages) {
    if (page.parentId === null) continue;
    const siblings = childrenByParent.get(page.parentId);
    if (siblings) siblings.push(page.id);
    else childrenByParent.set(page.parentId, [page.id]);
  }

  const countBelow = (rootId: string): number => {
    let count = 0;
    const pending = [...(childrenByParent.get(rootId) ?? [])];
    while (pending.length > 0) {
      const id = pending.pop()!;
      count += 1;
      pending.push(...(childrenByParent.get(id) ?? []));
    }
    return count;
  };

  return spaceRoots(pages).map((root) => ({ root, pageCount: countBelow(root.id) }));
}
