"use client";

import { useState, type ReactNode } from "react";
import { useLocale, useTranslations } from "next-intl";
import { parseAsString, useQueryState } from "nuqs";
import { History, Plus, RotateCcw, ShieldCheck } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import { Card, CardContent } from "@oba/ui/sky/card";
import { ListToolbar } from "@oba/ui/sky/list-toolbar";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { EmptyState, ListEmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { SearchInput } from "@oba/ui/sky/search-input";
import { NotFoundView } from "@/components/layout/not-found-view";
import { usePageTree, useRestorePage, useTrash } from "@/features/pages/hooks/use-pages";
import { pageErrorText } from "@/features/pages/lib/page-error";
import { childrenOf, findSectionRoot, pageTitle } from "@/features/pages/lib/page-tree";
import { isLevelAtLeast, KalkanLevel, type PageTrashItem } from "@/features/pages/schemas";
import { useIsOrganizationMember } from "@/hooks/use-is-organization-admin";
import { newPageHref, pageHistoryHref, pagePermissionsHref } from "@/lib/routes";
import { visiblePageIds } from "../lib/tree-search";
import { SectionTree } from "./section-tree";

/**
 * A space: the page tree under its root page, named by the root's title. A
 * slug that no visible root carries shows the not-found view, unless the
 * caller's trash holds that root: a member then gets its restore. With EDIT
 * on the space the tree can be rearranged and pages added. The root page's
 * history and access screens have no other way in from the space, so the
 * toolbar links them on the same terms as the root page. The search narrows
 * the tree in the browser, since the tree arrives whole.
 */
export function SectionView({ slug }: { slug: string }) {
  const t = useTranslations("sections");
  const tTree = useTranslations("sectionTree");
  const tPages = useTranslations("pages");
  const tPageView = useTranslations("pageView");
  const locale = useLocale();
  const [search, setSearch] = useQueryState("search", parseAsString);
  const [searchReset, setSearchReset] = useState(0);
  const isMember = useIsOrganizationMember();
  const { data, isPending, isError, error, refetch } = usePageTree();
  const pages = data?.data;
  const root = pages ? findSectionRoot(pages, slug) : null;
  const children = pages && root ? childrenOf(pages, root.id) : [];
  // The trash lists only the deletes the caller may undo, so a root found
  // there is one the caller may restore. A GUEST is refused the trash.
  const trash = useTrash({ enabled: isMember && pages !== undefined && !root });
  // The server refuses a GUEST every write whatever its level on the root.
  const canEdit = isMember && isLevelAtLeast(root?.level, KalkanLevel.EDIT);
  // Access is set on a section's root, by whoever MANAGEs it.
  const canManageAccess = isMember && isLevelAtLeast(root?.level, KalkanLevel.MANAGE);
  const canSeeHistory = isLevelAtLeast(root?.level, KalkanLevel.VIEW);
  const deletedRoot = deletedRootOf(trash.data?.data ?? [], slug);
  const title = root ? pageTitle(root, locale) : (deletedRoot?.title ?? null);
  const visibleIds =
    pages && root && search ? visiblePageIds(pages, root.id, search, locale) : undefined;
  const clearSearch = () => {
    void setSearch(null);
    setSearchReset((count) => count + 1);
  };

  let body: ReactNode;
  if (isPending) {
    body = <TableLoading label={t("loading")} />;
  } else if (isError || !pages) {
    body = (
      <LoadError
        title={t("loadError")}
        message={pageErrorText(error, tPages, "view.loadError")}
        onRetry={() => void refetch()}
        retryLabel={tPages("view.retry")}
      />
    );
  } else if (!root && isMember && trash.isError) {
    body = (
      <LoadError
        title={t("inTrash.loadError")}
        message={pageErrorText(trash.error, tPages, "view.loadError")}
        onRetry={() => void trash.refetch()}
        retryLabel={tPages("view.retry")}
      />
    );
  } else if (!root && isMember && trash.data === undefined) {
    body = <TableLoading label={t("loading")} />;
  } else if (!root && deletedRoot) {
    body = <SectionInTrash root={deletedRoot} />;
  } else if (!root) {
    body = <NotFoundView className="py-16" />;
  } else if (children.length === 0 || visibleIds?.size === 0) {
    body = (
      <ListEmptyState
        filtered={children.length > 0}
        onClearFilters={clearSearch}
        create={canEdit ? <NewPageButton parentId={root.id} /> : undefined}
        labels={{
          emptyTitle: tTree("empty.title"),
          emptyDescription: canEdit
            ? tTree("empty.editorDescription")
            : tTree("empty.readerDescription"),
          filteredTitle: tTree("filtered.title"),
          filteredDescription: tTree("filtered.description"),
          clearFilters: tTree("filtered.clear"),
        }}
      />
    );
  } else {
    body = (
      <Card className="py-4">
        <CardContent className="px-3">
          <SectionTree
            pages={pages}
            root={root}
            sectionTitle={pageTitle(root, locale)}
            canEdit={canEdit}
            visibleIds={visibleIds}
          />
        </CardContent>
      </Card>
    );
  }

  return (
    <div className="flex flex-col gap-6">
      {title !== null && <PageHeading title={title} />}
      {root && (
        <ListToolbar
          search={
            <SearchInput
              value={search}
              onSearchChange={(next) => void setSearch(next ?? null)}
              label={tTree("search")}
              clearLabel={tTree("searchClear")}
              resetSignal={searchReset}
            />
          }
          actions={
            <>
              {canSeeHistory && (
                <Button asChild variant="outline">
                  <Link href={pageHistoryHref(root.id)}>
                    <History aria-hidden="true" />
                    {tPageView("history")}
                  </Link>
                </Button>
              )}
              {canManageAccess && (
                <Button asChild variant="outline">
                  <Link href={pagePermissionsHref(root.id)}>
                    <ShieldCheck aria-hidden="true" />
                    {tPageView("permissions")}
                  </Link>
                </Button>
              )}
            </>
          }
          create={canEdit && <NewPageButton parentId={root.id} />}
        />
      )}
      {body}
    </div>
  );
}

/** The trash entry of the space's root: its path is the space's slug, compared without case. */
function deletedRootOf(trash: readonly PageTrashItem[], slug: string): PageTrashItem | undefined {
  return trash.find((item) => item.path.toLowerCase() === slug.toLowerCase());
}

/**
 * A section whose root page is in the caller's trash: when it was deleted,
 * and its restore. A restore brings back the pages the
 * delete took, so the section returns as it was.
 */
function SectionInTrash({ root }: { root: PageTrashItem }) {
  const t = useTranslations("sections.inTrash");
  const { formatDate } = useDateFormat();
  const restore = useRestorePage();
  const date = formatDate(root.deletedAt);

  return (
    <EmptyState
      title={t("title")}
      description={
        root.deletedByName
          ? t("description", { date, name: root.deletedByName })
          : t("descriptionUnknown", { date })
      }
      action={
        <Button onClick={() => restore.mutate(root.id)} disabled={restore.isPending}>
          <RotateCcw aria-hidden="true" />
          {t("restore")}
        </Button>
      }
    />
  );
}

/** Opens the page form with the given parent; the form is its own screen. */
function NewPageButton({ parentId }: { parentId: string }) {
  const t = useTranslations("sectionTree");
  return (
    <Button asChild>
      <Link href={newPageHref(parentId)}>
        <Plus aria-hidden="true" />
        {t("newPage")}
      </Link>
    </Button>
  );
}
