import { notFound } from "next/navigation";
import { redirect } from "@oba/shared/libs/i18n/navigation";
import { listPages } from "@/features/pages/api";
import { findPageByPath } from "@/features/pages/lib/page-tree";

type PagePathProps = { params: Promise<{ locale: string; section: string; path: string[] }> };

/**
 * Page Path
 *
 * Opens the page at a path of slugs, such as `/risks/kayit/R-01`: a link
 * between pages is written as that path, because a body is written before
 * the page it links to has an id. Redirects to the page's own screen; a path
 * the caller's tree does not hold answers 404, the same answer as a page they
 * may not see. A tree that cannot be read is not a missing page, so its error
 * reaches the route's error screen. The dashboard layout gates auth.
 */
export default async function PagePathPage({ params }: PagePathProps) {
  const { locale, section, path } = await params;
  const tree = await listPages();
  const page = findPageByPath(tree.data ?? [], [section, ...path]);
  if (page === null) notFound();
  redirect({ href: `/pages/${page.id}`, locale });
}
