import { Suspense } from "react";
import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";

import { DutyDetail } from "@/features/duties/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return {
    title: t("duty"),
    // The goal and the journal are untrusted text: a phone browser must not make links of it.
    formatDetection: { telephone: false, date: false, address: false, email: false, url: false },
  };
}

/**
 * One duty with its goal, limits and journal, where an admin starts or stops it.
 * The page of the journal lives in the URL, which needs a Suspense boundary.
 */
export default async function DutyRoute({ params }: { params: Promise<{ dutyId: string }> }) {
  const { dutyId } = await params;
  return (
    <Suspense>
      <DutyDetail dutyId={dutyId} />
    </Suspense>
  );
}
