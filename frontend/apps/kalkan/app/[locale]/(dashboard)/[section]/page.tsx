import { notFound } from "next/navigation";
import { PAGE_SLUG_PATTERN } from "@/features/pages/schemas";
import { SectionView } from "@/features/sections/components/section-view";

type SectionPageProps = { params: Promise<{ section: string }> };

/**
 * Section Page
 *
 * A space, opened by the slug of its root page, such as `/isms`. A segment
 * that cannot be a slug answers 404; whether a root of that slug exists is
 * known only from the page tree, so the view shows its own not-found state.
 * The tree comes from the page tree the dashboard layout prefetches for the
 * menu, so the page prefetches nothing itself.
 */
export default async function SectionPage({ params }: SectionPageProps) {
  const { section } = await params;
  if (!PAGE_SLUG_PATTERN.test(section)) notFound();
  return <SectionView slug={section} />;
}
