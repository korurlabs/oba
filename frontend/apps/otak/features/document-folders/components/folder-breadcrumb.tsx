"use client";

import { Fragment } from "react";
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
import { ancestorsOf, documentFolderHref } from "../lib/folder-tree";
import type { DocumentFolder } from "../schemas";

/** One step of the trail: its label and where it leads. */
type Crumb = { id: string; label: string; href: string };

/**
 * The way from the library root ("Documents") down to a folder, read from
 * the flat folder list. Every crumb but the last links to its folder. With
 * `current`, the trail ends in that item instead (a document shown inside the
 * folder), so the folder itself links too. A folder the list does not hold
 * leaves the root alone, as a link back to the library.
 */
export function FolderBreadcrumb({
  folders,
  folderId,
  current,
}: {
  folders: readonly DocumentFolder[];
  folderId: string | null;
  current?: string;
}) {
  const t = useTranslations("documents");

  const folder = folderId === null ? undefined : folders.find((item) => item.id === folderId);
  const trail = folder ? [...ancestorsOf(folders, folder.id), folder] : [];
  const links: Crumb[] = [
    { id: "root", label: t("title"), href: documentFolderHref(null) },
    ...trail.map((item) => ({ id: item.id, label: item.name, href: documentFolderHref(item.id) })),
  ];

  let page: string | null = null;
  if (current !== undefined) page = current;
  else if (folderId === null || folder) page = links.pop()?.label ?? null;

  return (
    <Breadcrumb aria-label={t("folders.breadcrumb")}>
      <BreadcrumbList>
        {links.map((crumb, index) => (
          <Fragment key={crumb.id}>
            <BreadcrumbItem>
              <BreadcrumbLink asChild>
                <Link href={crumb.href}>{crumb.label}</Link>
              </BreadcrumbLink>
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
