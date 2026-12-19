import { isLevelAtLeast, KalkanLevel, PAGE_LIMITS, type PageListItem } from "../schemas";
import { ancestorIds, childrenOf, depthOf } from "./page-tree";

/** Where a drop lands relative to the row under the pointer. */
export type DropZone = "before" | "after" | "inside";

/** The part of a row a drop needs: its box on screen and whether its children show below it. */
export type DropRow = { top: number; height: number; hasVisibleChildren: boolean };

/** Where a dropped page goes: under `parentId`, at `index` among the other children of that parent. */
export type DropTarget = { parentId: string; index: number };

/** Share of the row height, from each edge, that places a drop beside the row. */
const SIBLING_EDGE_RATIO = 0.25;

/**
 * The top and bottom quarter of a row place the drop beside it, the middle
 * half inside it. On an open row with visible children the bottom quarter
 * also means inside, because a line there would sit above its first child.
 */
export function zoneAt(row: DropRow, pointerY: number): DropZone {
  const offset = row.height > 0 ? (pointerY - row.top) / row.height : 0.5;
  if (offset < SIBLING_EDGE_RATIO) return "before";
  if (offset > 1 - SIBLING_EDGE_RATIO) return row.hasVisibleChildren ? "inside" : "after";
  return "inside";
}

/** How many levels a page and its subtree span: a page without children spans 1. */
export function subtreeHeight(pages: readonly PageListItem[], pageId: string): number {
  return (
    1 +
    childrenOf(pages, pageId).reduce(
      (max, child) => Math.max(max, subtreeHeight(pages, child.id)),
      0
    )
  );
}

/**
 * Where dropping `draggedId` in `zone` of the row `ontoId` puts the page, or
 * null when the server would refuse the move or it changes nothing. A page
 * cannot go into its own subtree, cannot become a space by landing beside a
 * root page, and cannot push its deepest page past the depth limit. A drop
 * inside a page makes it that page's last child.
 */
export function resolvePageDrop(
  pages: readonly PageListItem[],
  draggedId: string,
  ontoId: string,
  zone: DropZone
): DropTarget | null {
  const dragged = pages.find((page) => page.id === draggedId);
  const onto = pages.find((page) => page.id === ontoId);
  if (!dragged || !onto) return null;
  if (ontoId === draggedId || ancestorIds(pages, ontoId).includes(draggedId)) return null;

  const parentId = zone === "inside" ? onto.id : onto.parentId;
  if (parentId === null) return null;

  const parentDepth = zone === "inside" ? depthOf(onto) : depthOf(onto) - 1;
  if (parentDepth + subtreeHeight(pages, draggedId) > PAGE_LIMITS.maxDepth) return null;

  const siblings = childrenOf(pages, parentId).filter((page) => page.id !== draggedId);
  const ontoIndex = siblings.findIndex((page) => page.id === onto.id);
  const index = zone === "inside" ? siblings.length : zone === "before" ? ontoIndex : ontoIndex + 1;

  if (dragged.parentId === parentId) {
    const currentIndex = childrenOf(pages, parentId).findIndex((page) => page.id === draggedId);
    if (currentIndex === index) return null;
  }
  return { parentId, index };
}

/** What the reader is in the organization, as far as a move needs it. */
export type MoveRights = { isMember: boolean; isAdmin: boolean };

function rootLevelOf(pages: readonly PageListItem[], page: PageListItem) {
  const rootId = page.rootId ?? page.id;
  return pages.find((candidate) => candidate.id === rootId)?.level ?? null;
}

/**
 * Whether the reader may drag `page`, as the server would allow its move: a
 * page needs EDIT on its space, and a space needs an organization admin who
 * manages it.
 */
export function canDragPage(
  pages: readonly PageListItem[],
  page: PageListItem,
  rights: MoveRights
): boolean {
  if (page.parentId === null) {
    return rights.isAdmin && isLevelAtLeast(page.level, KalkanLevel.MANAGE);
  }
  return rights.isMember && isLevelAtLeast(rootLevelOf(pages, page), KalkanLevel.EDIT);
}

/**
 * Whether `dragged` may go under `parent`: a page needs EDIT on the space of
 * its new parent, a space needs MANAGE on it, as its access rules join that
 * space.
 */
export function canDropUnder(
  pages: readonly PageListItem[],
  dragged: PageListItem,
  parent: PageListItem,
  rights: MoveRights
): boolean {
  const level = rootLevelOf(pages, parent);
  if (dragged.parentId === null) return isLevelAtLeast(level, KalkanLevel.MANAGE);
  return rights.isMember && isLevelAtLeast(level, KalkanLevel.EDIT);
}
