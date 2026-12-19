"use client";

import { useCallback, useRef, useState, type ComponentType } from "react";
import { Folder, Plus } from "lucide-react";
import { useLocale, useTranslations } from "next-intl";
import type { SkyLinkProps } from "@oba/ui/sky/app-shell";
import { OPS_GRID_ACCENT, OPS_GRID_HIGHLIGHT, OPS_GRID_SURFACE } from "@oba/ui/components/ops-grid";
import { Button } from "@oba/ui/sky/button";
import {
  SidebarGroup,
  SidebarGroupAction,
  SidebarGroupContent,
  SidebarGroupLabel,
  SidebarMenu,
  SidebarMenuItem,
} from "@oba/ui/sky/sidebar";
import { NewChildPageField } from "@/features/pages/components/new-child-page-field";
import { PageTreeNode } from "@/features/pages/components/page-tree-node";
import { usePageTree } from "@/features/pages/hooks/use-pages";
import {
  ancestorIds,
  pageIdFromPathname,
  pageTitle,
  spaceRoots,
} from "@/features/pages/lib/page-tree";
import { isLevelAtLeast, KalkanLevel } from "@/features/pages/schemas";
import { useIsOrganizationAdmin, useIsOrganizationMember } from "@/hooks/use-is-organization-admin";
import { sectionHref } from "@/lib/routes";
import { cn } from "@/lib/utils";
import { PageTreeDnd } from "./page-tree-dnd";

/**
 * The "+" beside the Spaces label, in the look of the tree rows' "+". It shows
 * while the label is hovered or holds the focus, and always on a touch screen
 * below `md`.
 */
const ADD_SPACE_CLASS = cn(
  OPS_GRID_SURFACE,
  OPS_GRID_HIGHLIGHT,
  OPS_GRID_ACCENT,
  "top-1.5 right-1 [&>svg]:size-3.5",
  "group-focus-within/spaces-label:opacity-100 group-hover/spaces-label:opacity-100 md:opacity-0"
);

export type KalkanMenuProps = {
  /** The current path with the locale stripped, so it compares with the hrefs. */
  pathname: string;
  link: ComponentType<SkyLinkProps>;
};

/**
 * Kalkan's menu inside the sky shell's floating panel: every space the
 * reader can see as a page tree. A space is a root page, so the list is exactly the roots the cached
 * page tree holds, in their root order, each named by its own title and
 * drawn with the same icon: no space is known to the code. The spaces are
 * the only way to a page, so while the tree loads the menu shows skeleton
 * rows, when it fails it says so with a retry, and without a visible space
 * it says that too, instead of leaving an empty panel. A tree already loaded
 * stays in view when a later refetch fails. The trees start folded: on each navigation only
 * the rows above the page in view open by themselves, and a row the user
 * opened stays open until closed. A page can be dragged before, after or into
 * another page, and a space under a page. An organization ADMIN or OWNER, who alone
 * may create a space, gets a "+" beside the Spaces label that opens a name
 * field below the spaces; the new space opens in its editor.
 */
export function KalkanMenu({ pathname, link }: KalkanMenuProps) {
  const t = useTranslations("sidebar");
  const tErrors = useTranslations("errors");
  const locale = useLocale();
  const isMember = useIsOrganizationMember();
  const isAdmin = useIsOrganizationAdmin();
  const [addingSpace, setAddingSpace] = useState(false);
  const addSpaceRef = useRef<HTMLButtonElement>(null);
  const tree = usePageTree();
  const pages = tree.data?.data;
  // The rows the user opened, which stay open across navigation, and the rows
  // open now: those plus the ancestors of the page in view.
  const [userOpenIds, setUserOpenIds] = useState<ReadonlySet<string>>(() => new Set());
  const [openIds, setOpenIds] = useState<ReadonlySet<string>>(() => new Set());
  const [openedFor, setOpenedFor] = useState<string | null>(null);

  // On each new path the open rows become the user's rows plus the ancestors
  // of the page in view, so a branch opened only to reveal an earlier page
  // folds again and the page in view keeps its own children folded. A path
  // counts as handled only once the tree holds its page: a page just created
  // from the tree is routed to before the refetched tree arrives, and its
  // branch must still open then.
  const pageInView = pageIdFromPathname(pathname);
  if (
    pages &&
    openedFor !== pathname &&
    (pageInView === null || pages.some((page) => page.id === pageInView))
  ) {
    setOpenedFor(pathname);
    setOpenIds(new Set([...userOpenIds, ...ancestorIds(pages, pageInView)]));
  }

  const toggle = useCallback((pageId: string, open: boolean) => {
    const update = (current: ReadonlySet<string>) => {
      const next = new Set(current);
      if (open) next.add(pageId);
      else next.delete(pageId);
      return next;
    };
    setUserOpenIds(update);
    setOpenIds(update);
  }, []);
  const openRow = useCallback((pageId: string) => toggle(pageId, true), [toggle]);

  const cancelSpaceField = () => {
    // Escape hands the focus back to the "+" that opened the field.
    addSpaceRef.current?.focus();
    setAddingSpace(false);
  };

  const roots = pages ? spaceRoots(pages) : [];
  // The "+" needs the loaded roots, as the new space's slug must avoid theirs.
  const canAddSpace = isAdmin && pages !== undefined;
  const spaceField = addingSpace && canAddSpace && (
    <NewChildPageField
      parentId={null}
      siblingSlugs={roots.map((root) => root.slug)}
      onCancel={cancelSpaceField}
      onCreated={() => setAddingSpace(false)}
    />
  );

  return (
    <SidebarGroup className="py-0">
      <div className="group/spaces-label relative">
        <SidebarGroupLabel>{t("spaces")}</SidebarGroupLabel>
        {canAddSpace && (
          <SidebarGroupAction
            ref={addSpaceRef}
            className={cn(ADD_SPACE_CLASS, addingSpace && "md:opacity-100")}
            aria-label={t("addSpace")}
            aria-expanded={addingSpace}
            onClick={() => setAddingSpace(true)}
          >
            <Plus />
          </SidebarGroupAction>
        )}
      </div>
      <SidebarGroupContent>
        {pages ? (
          roots.length === 0 ? (
            <>
              <p className="text-muted-foreground px-2 py-1.5 text-sm">{t("spacesEmpty")}</p>
              {spaceField}
            </>
          ) : (
            <PageTreeDnd
              pages={pages}
              openIds={openIds}
              onOpen={openRow}
              isMember={isMember}
              isAdmin={isAdmin}
            >
              {(drag) => (
                <SidebarMenu className="gap-0.5">
                  {roots.map((root) => (
                    <PageTreeNode
                      drag={drag}
                      key={root.id}
                      page={root}
                      pages={pages}
                      section={{
                        label: pageTitle(root, locale),
                        href: sectionHref(root.slug),
                        icon: Folder,
                      }}
                      canEdit={isMember && isLevelAtLeast(root.level, KalkanLevel.EDIT)}
                      openIds={openIds}
                      onToggle={toggle}
                      pathname={pathname}
                      link={link}
                    />
                  ))}
                  {spaceField && <SidebarMenuItem>{spaceField}</SidebarMenuItem>}
                </SidebarMenu>
              )}
            </PageTreeDnd>
          )
        ) : tree.isError ? (
          <div role="alert" className="flex flex-col items-start gap-1.5 px-2 py-1.5">
            <p className="text-error text-sm">{t("spacesLoadError")}</p>
            <Button variant="outline" size="xs" onClick={() => void tree.refetch()}>
              {tErrors("tryAgain")}
            </Button>
          </div>
        ) : (
          <SidebarMenu className="gap-0.5" aria-busy="true" aria-label={t("spacesLoading")}>
            {Array.from({ length: 3 }, (_, index: number) => (
              <SidebarMenuItem key={index}>
                <div className="bg-muted h-8 animate-pulse rounded-md" />
              </SidebarMenuItem>
            ))}
          </SidebarMenu>
        )}
      </SidebarGroupContent>
    </SidebarGroup>
  );
}
