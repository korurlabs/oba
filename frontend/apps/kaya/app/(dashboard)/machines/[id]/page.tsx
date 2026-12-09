import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";

import { MachineDetail } from "@/features/machines/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("machine") };
}

/** One machine: its user, token, usage and actions. */
export default async function MachineRoute({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <MachineDetail machineId={id} />;
}
