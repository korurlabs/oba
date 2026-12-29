import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";

import { DutyDetail } from "@/features/duties/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("duty") };
}

/** One duty with its goal and limits, where an admin starts or stops it. */
export default async function DutyRoute({ params }: { params: Promise<{ dutyId: string }> }) {
  const { dutyId } = await params;
  return <DutyDetail dutyId={dutyId} />;
}
