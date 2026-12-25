"use client";

import { Fragment, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { Link } from "@oba/shared/libs/i18n/navigation";
import {
  Breadcrumb,
  BreadcrumbItem,
  BreadcrumbLink,
  BreadcrumbList,
  BreadcrumbPage,
  BreadcrumbSeparator,
} from "@oba/ui/components/breadcrumb";
import { cn } from "@/lib/utils";
import { useFolderDropTarget } from "../hooks/use-folder-drop-target";
import { ancestorsOf, documentFolderHref } from "../lib/folder-tree";
import type { DocumentFolder } from "../schemas";

/** One step of the trail: its label, where it leads and its folder (null for the root). */
type Crumb = { id: string; label: string; href: string; folderId: string | null };

/**
 * The way from the library root ("My files") down to a folder, read from
 * the flat folder list. Every crumb but the last links to its folder. With
 * `current`, the trail ends in that item instead (a document shown inside the
 * folder), so the folder itself links too. A folder the list does not hold
 * leaves the root alone, as a link back to the library. With `aboveTitle`,
 * inside the library's drag and drop, the trail stands above the folder's own
 * name and so leaves it out, and a dragged folder or document dropped on a
 * linked step moves there.
 */
export function FolderBreadcrumb({
  folders,
  folderId,
  current,
  aboveTitle = false,
}: {
  folders: readonly DocumentFolder[];
  folderId: string | null;
  current?: string;
  aboveTitle?: boolean;
}) {
  const t = useTranslations("documents");

  const folder = folderId === null ? undefined : folders.find((item) => item.id === folderId);
  const trail = folder ? [...ancestorsOf(folders, folder.id), folder] : [];
  const links: Crumb[] = [
    { id: "root", label: t("title"), href: documentFolderHref(null), folderId: null },
    ...trail.map((item) => ({
      id: item.id,
      label: item.name,
      href: documentFolderHref(item.id),
      folderId: item.id,
    })),
  ];

  let page: string | null = null;
  if (current !== undefined) page = current;
  else if (folderId === null || folder) page = links.pop()?.label ?? null;
  if (aboveTitle) page = null;

  return (
    <Breadcrumb aria-label={t("folders.breadcrumb")}>
      <BreadcrumbList className={cn(aboveTitle && "[&_a]:text-link gap-1 text-[12.5px] sm:gap-1")}>
        {links.map((crumb, index) => (
          <Fragment key={crumb.id}>
            <BreadcrumbItem>
              {aboveTitle ? (
                <DropCrumb folderId={crumb.folderId} folders={folders}>
                  <BreadcrumbLink asChild>
                    <Link href={crumb.href}>{crumb.label}</Link>
                  </BreadcrumbLink>
                </DropCrumb>
              ) : (
                <BreadcrumbLink asChild>
                  <Link href={crumb.href}>{crumb.label}</Link>
                </BreadcrumbLink>
              )}
            </BreadcrumbItem>
            {(page !== null || index < links.length - 1) && <BreadcrumbSeparator />}
          </Fragment>
        ))}
        {page !== null && (
          <BreadcrumbItem>
            <BreadcrumbPage>{page}</BreadcrumbPage>
          </BreadcrumbItem>
        )}
      </BreadcrumbList>
    </Breadcrumb>
  );
}

/** A linked step of the trail that takes a dragged folder or document, marked while it would. */
function DropCrumb({
  folderId,
  folders,
  children,
}: {
  folderId: string | null;
  folders: readonly DocumentFolder[];
  children: ReactNode;
}) {
  const { setNodeRef, isTarget } = useFolderDropTarget(
    `crumb:${folderId ?? "root"}`,
    folderId,
    folders
  );
  return (
    <span
      ref={setNodeRef}
      className={cn("-mx-1 rounded-sm px-1", isTarget && "bg-primary/10 ring-primary ring-2")}
    >
      {children}
    </span>
  );
}
