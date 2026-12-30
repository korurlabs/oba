import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";

import { DutyFormPage } from "@/features/duties/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("editDuty") };
}

/** Where an admin or owner changes a duty; saving neither starts nor stops it. */
export default async function EditDutyRoute({ params }: { params: Promise<{ dutyId: string }> }) {
  const { dutyId } = await params;
  return <DutyFormPage dutyId={dutyId} />;
}
