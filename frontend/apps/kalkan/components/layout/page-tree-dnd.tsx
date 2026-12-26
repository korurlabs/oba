"use client";

import {
  useEffect,
  useRef,
  useState,
  useSyncExternalStore,
  type ReactNode,
  type MouseEvent,
} from "react";
import { createPortal } from "react-dom";
import {
  DndContext,
  DragOverlay,
  PointerSensor,
  useSensor,
  useSensors,
  type CollisionDetection,
  type DragEndEvent,
  type DragMoveEvent,
  type DragStartEvent,
} from "@dnd-kit/core";
import { FileText, Folder } from "lucide-react";
import { useLocale } from "next-intl";
import { MoveSpaceDialog } from "@/features/pages/components/move-space-dialog";
import {
  PAGE_DROP_ROW_ATTRIBUTE,
  type PageTreeDrag,
} from "@/features/pages/components/page-tree-node";
import {
  canDragPage,
  canDropUnder,
  resolvePageDrop,
  zoneAt,
  type DropTarget,
  type DropZone,
} from "@/features/pages/lib/page-drop";
import { childrenOf, pageTitle } from "@/features/pages/lib/page-tree";
import type { PageListItem } from "@/features/pages/schemas";
import { useMoveSectionPage } from "@/features/sections/hooks/use-move-section-page";
import { planMove } from "@/features/sections/lib/tree-moves";

/** How long a dragged page rests inside a closed row before the row opens. */
const EXPAND_DELAY_MS = 600;

/** The pointer travel that starts a drag, so a click on a row still follows its link. */
const DRAG_DISTANCE_PX = 6;

type RowHit = { top: number; height: number; pointerY: number };
type Drop = { id: string; zone: DropZone; target: DropTarget };

/**
 * The row under the pointer, measured live: a row that opens during the drag
 * pushes the rows below it down, so rects taken at the start go stale. Only
 * the menu's rows carry the drop attribute.
 */
const rowCollision: CollisionDetection = ({ pointerCoordinates }) => {
  if (!pointerCoordinates) return [];
  for (const element of document.elementsFromPoint(pointerCoordinates.x, pointerCoordinates.y)) {
    const row = element.closest(`[${PAGE_DROP_ROW_ATTRIBUTE}]`);
    const id = row?.getAttribute(PAGE_DROP_ROW_ATTRIBUTE);
    if (!row || !id) continue;
    const box = row.getBoundingClientRect();
    const hit: RowHit = { top: box.top, height: box.height, pointerY: pointerCoordinates.y };
    return [{ id, data: { hit } }];
  }
  return [];
};

export type PageTreeDndProps = {
  /** The organization's whole tree, flat, as `usePageTree` gives it. */
  pages: readonly PageListItem[];
  /** The pages whose children show. */
  openIds: ReadonlySet<string>;
  onOpen: (pageId: string) => void;
  isMember: boolean;
  isAdmin: boolean;
  children: (drag: PageTreeDrag) => ReactNode;
};

/**
 * Lets the menu's pages be dragged before, after or into another page, as
 * the server allows: a page moves within the spaces the reader may edit, and
 * a space goes under a page only for an organization admin who manages both
 * spaces. A space moved under a page loses its own access rules to the
 * target's space, so that move asks first. The move's toasts report the
 * result, and a refusal of the server shows as its error.
 */
export function PageTreeDnd({
  pages,
  openIds,
  onOpen,
  isMember,
  isAdmin,
  children,
}: PageTreeDndProps) {
  const locale = useLocale();
  const move = useMoveSectionPage();
  const justDropped = useRef(false);
  // The drop the last pointer move resolved, read at the drop itself rather
  // than from a render that may predate that move.
  const dropRef = useRef<Drop | null>(null);
  const [activeId, setActiveId] = useState<string | null>(null);
  const [over, setOver] = useState<Drop | null>(null);
  const [pendingSpace, setPendingSpace] = useState<{ pageId: string; target: DropTarget } | null>(
    null
  );
  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: DRAG_DISTANCE_PX } })
  );

  const byId = new Map(pages.map((page) => [page.id, page]));
  const rights = { isMember, isAdmin };
  const canDrag = (page: PageListItem) => !move.isPending && canDragPage(pages, page, rights);
  const canDropInto = (dragged: PageListItem, parent: PageListItem) =>
    canDropUnder(pages, dragged, parent, rights);

  const handleDragMove = (event: DragMoveEvent) => {
    const dragged = byId.get(String(event.active.id));
    const collision = event.collisions?.[0];
    const hit = collision?.data?.hit as RowHit | undefined;
    let next: Drop | null = null;
    if (dragged && collision && hit) {
      const id = String(collision.id);
      const hasVisibleChildren = openIds.has(id) && childrenOf(pages, id).length > 0;
      const zone = zoneAt({ top: hit.top, height: hit.height, hasVisibleChildren }, hit.pointerY);
      const target = resolvePageDrop(pages, dragged.id, id, zone);
      const parent = target ? byId.get(target.parentId) : undefined;
      if (target && parent && canDropInto(dragged, parent)) next = { id, zone, target };
    }
    dropRef.current = next;
    setOver((current) =>
      current?.id === next?.id && current?.zone === next?.zone ? current : next
    );
  };

  const endDrag = () => {
    setActiveId(null);
    setOver(null);
    dropRef.current = null;
    justDropped.current = true;
    setTimeout(() => {
      justDropped.current = false;
    }, 0);
  };

  const runMove = (pageId: string, target: DropTarget) => {
    move.mutate(planMove(pages, pageId, target), { onSuccess: () => onOpen(target.parentId) });
  };

  const handleDragEnd = (event: DragEndEvent) => {
    const drop = dropRef.current;
    const pageId = String(event.active.id);
    endDrag();
    if (drop === null || move.isPending) return;
    if (byId.get(pageId)?.parentId === null) {
      setPendingSpace({ pageId, target: drop.target });
      return;
    }
    runMove(pageId, drop.target);
  };

  // A closed row with children opens when a dragged page rests inside it, so
  // the page can be dropped among those children.
  const expandId =
    over?.zone === "inside" && !openIds.has(over.id) && childrenOf(pages, over.id).length > 0
      ? over.id
      : null;
  useEffect(() => {
    if (expandId === null) return;
    const timer = setTimeout(() => onOpen(expandId), EXPAND_DELAY_MS);
    return () => clearTimeout(timer);
  }, [expandId, onOpen]);

  // The release of a drag must not also follow the link it ends on.
  const swallowClickAfterDrop = (event: MouseEvent) => {
    if (!justDropped.current) return;
    event.preventDefault();
    event.stopPropagation();
  };

  const active = activeId === null ? undefined : byId.get(activeId);
  const pendingPage = pendingSpace ? byId.get(pendingSpace.pageId) : undefined;
  const pendingParent = pendingSpace ? byId.get(pendingSpace.target.parentId) : undefined;
  const ActiveIcon = active?.parentId === null ? Folder : FileText;

  return (
    <DndContext
      sensors={sensors}
      collisionDetection={rowCollision}
      onDragStart={(event: DragStartEvent) => setActiveId(String(event.active.id))}
      onDragMove={handleDragMove}
      onDragEnd={handleDragEnd}
      onDragCancel={endDrag}
    >
      <div onClickCapture={swallowClickAfterDrop}>{children({ activeId, over, canDrag })}</div>
      <SidebarDragOverlay>
        {active ? (
          <div className="bg-sidebar border-primary/50 flex items-center gap-2 rounded-md border px-3 py-1.5 text-sm shadow-lg">
            <ActiveIcon aria-hidden="true" className="size-4 shrink-0" />
            <span className="truncate">{pageTitle(active, locale)}</span>
          </div>
        ) : null}
      </SidebarDragOverlay>
      <MoveSpaceDialog
        open={pendingSpace !== null}
        onOpenChange={(open) => {
          if (!open) setPendingSpace(null);
        }}
        space={pendingPage ? pageTitle(pendingPage, locale) : ""}
        target={pendingParent ? pageTitle(pendingParent, locale) : ""}
        onConfirm={() => {
          if (pendingSpace) runMove(pendingSpace.pageId, pendingSpace.target);
          setPendingSpace(null);
        }}
      />
    </DndContext>
  );
}

const subscribeToNothing = () => () => {};

/**
 * The row that follows the pointer while a page is dragged. The sky panel's
 * backdrop filter makes the panel the containing block of fixed elements, so
 * an overlay drawn inside it would sit offset from the pointer; it is drawn
 * on the document body instead, in the sidebar's slot so it keeps the
 * panel's colour tokens. The portal waits for the client, as the server has
 * no document body.
 */
function SidebarDragOverlay({ children }: { children: ReactNode }) {
  const isClient = useSyncExternalStore(
    subscribeToNothing,
    () => true,
    () => false
  );
  if (!isClient) return null;
  return createPortal(
    <DragOverlay>
      {children ? (
        <div data-slot="sidebar" data-variant="floating" className="text-sidebar-foreground">
          {children}
        </div>
      ) : null}
    </DragOverlay>,
    document.body
  );
}
