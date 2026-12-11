"use client";

import { useState, type ComponentType } from "react";
import { Folder, LayoutDashboard } from "lucide-react";
import { useLocale, useTranslations } from "next-intl";
import { SkyNavEntry, type SkyLinkProps, type SkyNavItem } from "@oba/ui/sky/app-shell";
import { Button } from "@oba/ui/sky/button";
import {
  SidebarGroup,
  SidebarGroupContent,
  SidebarMenu,
  SidebarMenuItem,
} from "@oba/ui/sky/sidebar";
import { PageTreeNode } from "@/features/pages/components/page-tree-node";
import { usePageTree } from "@/features/pages/hooks/use-pages";
import {
  ancestorIds,
  pageIdFromPathname,
  pageTitle,
  spaceRoots,
} from "@/features/pages/lib/page-tree";
import { isLevelAtLeast, KalkanLevel } from "@/features/pages/schemas";
import { useIsOrganizationMember } from "@/hooks/use-is-organization-admin";
import { sectionHref } from "@/lib/routes";

export type KalkanMenuProps = {
  /** The current path with the locale stripped, so it compares with the hrefs. */
  pathname: string;
  link: ComponentType<SkyLinkProps>;
};

/**
 * Kalkan's menu inside the sky shell's floating panel: Overview, the
 * dashboard, as a plain link, then every space the reader can see as a page
 * tree. A space is a root page, so the list is exactly the roots the cached
 * page tree holds, in their root order, each named by its own title and
 * drawn with the same icon: no space is known to the code. The spaces are
 * the only way to a page, so while the tree loads the menu shows skeleton
 * rows, when it fails it says so with a retry, and without a visible space
 * it says that too, instead of leaving only Overview. A tree already loaded
 * stays in view when a later refetch fails. The trees start folded: on each navigation only
 * the rows above the page in view open by themselves, and a row the user
 * opened stays open until closed.
 */
export function KalkanMenu({ pathname, link }: KalkanMenuProps) {
  const t = useTranslations("sidebar");
  const tErrors = useTranslations("errors");
  const locale = useLocale();
  const isMember = useIsOrganizationMember();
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

  const toggle = (pageId: string, open: boolean) => {
    const update = (current: ReadonlySet<string>) => {
      const next = new Set(current);
      if (open) next.add(pageId);
      else next.delete(pageId);
      return next;
    };
    setUserOpenIds(update);
    setOpenIds(update);
  };

  const overview: SkyNavItem = { label: t("overview"), href: "/", icon: LayoutDashboard };

  return (
    <>
      <SidebarGroup className="py-0">
        <SidebarGroupContent>
          <SidebarMenu className="gap-0.5">
            <SkyNavEntry item={overview} pathname={pathname} link={link} />
          </SidebarMenu>
        </SidebarGroupContent>
      </SidebarGroup>
      <SidebarGroup className="py-0">
        <SidebarGroupContent>
          {pages ? (
            spaceRoots(pages).length === 0 ? (
              <p className="text-muted-foreground px-2 py-1.5 text-sm">{t("spacesEmpty")}</p>
            ) : (
              <SidebarMenu className="gap-0.5">
                {spaceRoots(pages).map((root) => (
                  <PageTreeNode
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
              </SidebarMenu>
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
    </>
  );
}
