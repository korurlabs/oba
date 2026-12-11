"use client";

import { useLocale, useTranslations } from "next-intl";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Card, CardDescription, CardHeader, CardTitle } from "@oba/ui/sky/card";
import { EmptyState } from "@oba/ui/sky/page-states";
import { pageTitle } from "@/features/pages/lib/page-tree";
import { sectionHref } from "@/lib/routes";
import type { SectionCount } from "../lib/section-counts";

/**
 * A card per space the user can see, in the order of the sidebar, each with
 * its root page's title, its page count and a link to the space. Without a
 * visible space it says so, as the reader holds no level on any root.
 */
export function SectionCards({ counts }: { counts: readonly SectionCount[] }) {
  const t = useTranslations("overview");
  const locale = useLocale();

  if (counts.length === 0) {
    return <EmptyState title={t("empty")} description={t("emptyHint")} />;
  }

  return (
    <ul className="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-3">
      {counts.map(({ root, pageCount }) => (
        <li key={root.id}>
          <Link
            href={sectionHref(root.slug)}
            className="focus-visible:ring-ring block rounded-xl focus-visible:ring-2 focus-visible:outline-none"
          >
            <Card className="gap-2 py-4 transition-shadow hover:shadow-md">
              <CardHeader className="px-4">
                <CardTitle>{pageTitle(root, locale)}</CardTitle>
                <CardDescription className="tabular-nums">
                  {t("pageCount", { count: pageCount })}
                </CardDescription>
              </CardHeader>
            </Card>
          </Link>
        </li>
      ))}
    </ul>
  );
}
