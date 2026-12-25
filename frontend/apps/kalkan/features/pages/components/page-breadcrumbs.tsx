"use client";

import { Fragment } from "react";
import { useLocale, useTranslations } from "next-intl";
import { Link } from "@oba/shared/libs/i18n/navigation";
import {
  Breadcrumb,
  BreadcrumbItem,
  BreadcrumbLink,
  BreadcrumbList,
  BreadcrumbPage,
  BreadcrumbSeparator,
} from "@oba/ui/components/breadcrumb";
import { ancestorsOf } from "@/features/sections/lib/tree-moves";
import { pageHref, sectionHref } from "@/lib/routes";
import { pageTitle } from "../lib/page-tree";
import type { PageDetail, PageListItem } from "../schemas";

/** One step of the trail: its label and where it leads. */
type Crumb = { id: string; label: string; href: string };

/**
 * The way from the page's space down to the page, read from the shared page
 * tree. A root page is named by its title and linked as its space, so the
 * trail starts where the sidebar does; any other page links to its own view. Until
 * the tree has loaded the trail holds the page alone. A phone leaves the page
 * itself out, as its title stands right below the trail.
 */
export function PageBreadcrumbs({
  page,
  title,
  pages,
}: {
  page: Pick<PageDetail, "id" | "parentId" | "slug">;
  title: string;
  pages: readonly PageListItem[];
}) {
  const t = useTranslations("pageView");
  const locale = useLocale();

  const crumbOf = (candidate: Pick<PageListItem, "id" | "parentId" | "slug" | "titles">): Crumb => {
    const label = pageTitle(candidate, locale);
    const href = candidate.parentId === null ? sectionHref(candidate.slug) : pageHref(candidate.id);
    return { id: candidate.id, label, href };
  };

  const crumbs = ancestorsOf(pages, page.id).map(crumbOf);
  // A root page sits below its space in the trail.
  if (page.parentId === null) {
    const self = pages.find((candidate) => candidate.id === page.id);
    const sectionCrumb = self ? crumbOf(self) : null;
    if (sectionCrumb && sectionCrumb.href !== pageHref(page.id)) crumbs.push(sectionCrumb);
  }

  return (
    <Breadcrumb aria-label={t("breadcrumb")}>
      <BreadcrumbList>
        {crumbs.map((crumb, index) => (
          <Fragment key={crumb.id + crumb.href}>
            <BreadcrumbItem>
              <BreadcrumbLink asChild>
                <Link href={crumb.href}>{crumb.label}</Link>
              </BreadcrumbLink>
            </BreadcrumbItem>
            <BreadcrumbSeparator
              className={index === crumbs.length - 1 ? "max-md:hidden" : undefined}
            />
          </Fragment>
        ))}
        <BreadcrumbItem className="max-md:hidden">
          <BreadcrumbPage>{title}</BreadcrumbPage>
        </BreadcrumbItem>
      </BreadcrumbList>
    </Breadcrumb>
  );
}
