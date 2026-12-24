"use client";

import { useRef, useState, type ComponentType } from "react";
import { useDraggable } from "@dnd-kit/core";
import { ChevronRight, Plus } from "lucide-react";
import { useLocale, useTranslations } from "next-intl";
import { OPS_GRID_ACCENT, OPS_GRID_HIGHLIGHT, OPS_GRID_SURFACE } from "@oba/ui/components/ops-grid";
import {
  isNavItemActive,
  matchesPath,
  type SkyLinkProps,
  type SkyNavItem,
} from "@oba/ui/sky/app-shell";
import {
  SidebarMenuAction,
  SidebarMenuButton,
  SidebarMenuItem,
  SidebarMenuSub,
  SidebarMenuSubButton,
  SidebarMenuSubItem,
} from "@oba/ui/sky/sidebar";
import { pageHref } from "@/lib/routes";
import { cn } from "@/lib/utils";
import type { DropZone } from "../lib/page-drop";
import { childrenOf, depthOf, pageTitle } from "../lib/page-tree";
import { PAGE_LIMITS, type PageListItem } from "../schemas";
import { NewChildPageField } from "./new-child-page-field";

/**
 * The "+" in the look of the organization selector's grid panel, at row size.
 * It shows while its own row is hovered or holds the focus, and always on a
 * touch screen below `md`. The row group is the row's own line, not the list
 * item, because a list item also holds the rows below it: hovering a child
 * must not light up every "+" above it. While hidden it takes no clicks, as it
 * lies over the end of the title.
 */
const ADD_ACTION_CLASS = cn(
  OPS_GRID_SURFACE,
  OPS_GRID_HIGHLIGHT,
  OPS_GRID_ACCENT,
  "focus-visible:ring-2 [&>svg]:size-3.5",
  "md:pointer-events-none md:opacity-0",
  "group-focus-within/tree-row:pointer-events-auto group-focus-within/tree-row:opacity-100",
  "group-hover/tree-row:pointer-events-auto group-hover/tree-row:opacity-100"
);

/** The attribute that marks a row's own line as a place to drop a page on. */
export const PAGE_DROP_ROW_ATTRIBUTE = "data-page-drop-row";

/** How a drop shows on a row: a line above or below it, or a tint when it lands inside. */
const DROP_ZONE_CLASS: Record<DropZone, string> = {
  before: "before:bg-primary before:absolute before:inset-x-0 before:-top-px before:h-0.5",
  after: "after:bg-primary after:absolute after:inset-x-0 after:-bottom-px after:h-0.5",
  inside: "bg-primary/10 ring-primary/40 rounded-md ring-1",
};

/** The drag state of the menu's tree, shared by every row. */
export type PageTreeDrag = {
  /** The page being dragged, or null. */
  activeId: string | null;
  /** The row a drop would land on and where, or null when a drop changes nothing. */
  over: { id: string; zone: DropZone } | null;
  /** Whether the reader may drag this page somewhere else. */
  canDrag: (page: PageListItem) => boolean;
};

export type PageTreeNodeProps = {
  page: PageListItem;
  /** The organization's whole tree, flat, as `usePageTree` gives it. */
  pages: readonly PageListItem[];
  /** Whether the reader may add pages in this space: a member with EDIT on its root. */
  canEdit: boolean;
  /** The pages whose children show. */
  openIds: ReadonlySet<string>;
  onToggle: (pageId: string, open: boolean) => void;
  /** The current path with the locale stripped, so it compares with the hrefs. */
  pathname: string;
  link: ComponentType<SkyLinkProps>;
  /**
   * Set on a space's root page: the row is then the space's menu link,
   * with its icon and route, in place of the page's own link.
   */
  section?: SkyNavItem;
  /** The tree's drag state; without it the rows cannot be dragged. */
  drag?: PageTreeDrag;
};

/**
 * A long page title wraps onto the next lines instead of being cut off, so
 * the whole name stays readable in a narrow menu. It wraps between words; only
 * a word longer than the whole line breaks. The row grows with it, and its
 * actions stay on the first line.
 */
// Important, as it overrides the `truncate` the sky menu button gives its last span.
const WRAP_LABEL_CLASS =
  "leading-snug [&>span:last-child]:min-w-0 [&>span:last-child]:whitespace-normal! [&>span:last-child]:[overflow-wrap:break-word]";

/**
 * One page of the menu's tree with the pages under it, to any depth. A
 * chevron folds the children open and shut, and a "+" opens a name field
 * under the row that adds a child page. The "+" shows only to a reader who
 * may edit the space, and not on a page at the deepest level the server
 * allows. With a drag state the row can be dragged onto another row, and it
 * shows where a page dragged over it would land.
 */
export function PageTreeNode({
  page,
  pages,
  canEdit,
  openIds,
  onToggle,
  pathname,
  link: Link,
  section,
  drag,
}: PageTreeNodeProps) {
  const t = useTranslations("sidebar");
  const locale = useLocale();
  const [adding, setAdding] = useState(false);
  const addRef = useRef<HTMLButtonElement>(null);

  const children = childrenOf(pages, page.id);
  const hasChildren = children.length > 0;
  const expanded = hasChildren && openIds.has(page.id);
  const canAdd = canEdit && depthOf(page) < PAGE_LIMITS.maxDepth;
  const label = section?.label ?? pageTitle(page, locale);
  const href = section?.href ?? pageHref(page.id);
  const isActive = section ? isNavItemActive(pathname, section) : matchesPath(pathname, href);
  // Only the row's listeners are taken, not its button role: the row holds a
  // link and buttons of its own, and a click without a drag still follows the link.
  const draggable = useDraggable({ id: page.id, disabled: !drag?.canDrag(page) });
  const dropZone = drag?.over?.id === page.id ? drag.over.zone : null;
  const rowProps = {
    ref: draggable.setNodeRef,
    ...draggable.listeners,
    [PAGE_DROP_ROW_ATTRIBUTE]: page.id,
    className: cn(
      "group/tree-row relative",
      drag?.activeId === page.id && "opacity-50",
      dropZone && DROP_ZONE_CLASS[dropZone]
    ),
  };

  // The new page sits under this row, so the row opens to show it once the
  // refetched tree holds it.
  const closeField = (parentId: string) => {
    setAdding(false);
    onToggle(parentId, true);
  };
  const cancelField = () => {
    // Escape hands the focus back to the "+" that opened the field.
    addRef.current?.focus();
    setAdding(false);
  };

  // The actions sit at the row's right end: the chevron outermost, the "+"
  // beside it. Each takes a 20px square with a 4px gap. From `md` up the "+"
  // shows on hover only and lies over the title, so the title keeps room for
  // the chevron alone; below `md` both always show and both get room.
  const actionCount = (hasChildren ? 1 : 0) + (canAdd ? 1 : 0);
  const addRight = hasChildren ? "right-7" : "right-1";
  const actionTop = section ? "peer-data-[size=default]/menu-button:top-2" : "top-1";

  const actions = (
    <>
      {hasChildren && (
        <SidebarMenuAction
          className={cn(actionTop, "right-1")}
          aria-expanded={expanded}
          aria-label={t(expanded ? "collapse" : "expand", { name: label })}
          onClick={() => onToggle(page.id, !expanded)}
        >
          <ChevronRight className={cn("transition-transform", expanded && "rotate-90")} />
        </SidebarMenuAction>
      )}
      {canAdd && (
        <SidebarMenuAction
          ref={addRef}
          className={cn(
            ADD_ACTION_CLASS,
            actionTop,
            addRight,
            adding && "md:pointer-events-auto md:opacity-100"
          )}
          aria-label={t("addChild", { name: label })}
          aria-expanded={adding}
          onClick={() => setAdding(true)}
        >
          <Plus />
        </SidebarMenuAction>
      )}
    </>
  );

  const childSlugs = children.map((child) => child.slug);
  const field = adding && (
    <NewChildPageField
      parentId={page.id}
      siblingSlugs={childSlugs}
      onCancel={cancelField}
      onCreated={closeField}
    />
  );

  const subtree = expanded && (
    <SidebarMenuSub className={cn("mr-0 pr-0 pl-2", !section && "ml-1")}>
      {children.map((child) => (
        <PageTreeNode
          key={child.id}
          page={child}
          pages={pages}
          canEdit={canEdit}
          openIds={openIds}
          onToggle={onToggle}
          pathname={pathname}
          link={Link}
          drag={drag}
        />
      ))}
    </SidebarMenuSub>
  );

  if (section) {
    return (
      <SidebarMenuItem>
        <div {...rowProps}>
          <SidebarMenuButton
            asChild
            isActive={isActive}
            tooltip={label}
            className={cn(
              // The icon-only menu keeps its square buttons.
              "h-auto min-h-9 gap-3 px-3 py-2 group-data-[collapsible=icon]:min-h-0",
              WRAP_LABEL_CLASS,
              actionCount === 1 && "group-has-data-[sidebar=menu-action]/menu-item:pr-8",
              actionCount === 2 && "group-has-data-[sidebar=menu-action]/menu-item:pr-14",
              canAdd &&
                (hasChildren
                  ? "md:group-has-data-[sidebar=menu-action]/menu-item:pr-8"
                  : "md:group-has-data-[sidebar=menu-action]/menu-item:pr-3")
            )}
          >
            <Link href={href} draggable={false}>
              <section.icon className="mt-0.5 shrink-0 self-start group-data-[collapsible=icon]:mt-0 group-data-[collapsible=icon]:self-center" />
              <span>{label}</span>
            </Link>
          </SidebarMenuButton>
          {actions}
        </div>
        {field}
        {subtree}
      </SidebarMenuItem>
    );
  }

  return (
    <SidebarMenuSubItem>
      <div {...rowProps}>
        <SidebarMenuSubButton
          asChild
          isActive={isActive}
          className={cn(
            "h-auto min-h-7 py-1",
            WRAP_LABEL_CLASS,
            actionCount === 1 && "pr-7",
            actionCount === 2 && "pr-13",
            canAdd && (hasChildren ? "md:pr-7" : "md:pr-2")
          )}
        >
          <Link href={href} draggable={false}>
            <span>{label}</span>
          </Link>
        </SidebarMenuSubButton>
        {actions}
      </div>
      {field}
      {subtree}
    </SidebarMenuSubItem>
  );
}
