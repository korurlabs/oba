import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";

import { PlanDetail } from "@/features/plans/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("plan") };
}

/** One plan with its outline, document, versions, feedback and planning handoff. */
export default async function PlanRoute({ params }: { params: Promise<{ planId: string }> }) {
  const { planId } = await params;
  return <PlanDetail planId={planId} />;
}
