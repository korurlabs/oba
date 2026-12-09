import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";

import { ChangeDetail } from "@/features/changes/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("change") };
}

/** One config change with its diff, reviews and the viewer's actions. */
export default async function ChangeRoute({ params }: { params: Promise<{ versionId: string }> }) {
  const { versionId } = await params;
  return <ChangeDetail versionId={versionId} />;
}
