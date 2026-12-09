import { redirect } from "@oba/shared/libs/i18n/navigation";
import { drillsHrefWithQuery } from "@/features/drills/lib/drill-routes";

interface DisasterDrillsRedirectProps {
  params: Promise<{ locale: string }>;
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}

/**
 * The drill register moved from `/disaster-drills` to `/drills`, since a
 * drill now also tests a procedure or a response, not only a recovery.
 * Bookmarks and links already sent still use the old path; they land on the
 * register with their filters kept.
 */
export default async function DisasterDrillsRedirect({
  params,
  searchParams,
}: DisasterDrillsRedirectProps) {
  const { locale } = await params;
  redirect({ href: drillsHrefWithQuery(await searchParams), locale });
}
