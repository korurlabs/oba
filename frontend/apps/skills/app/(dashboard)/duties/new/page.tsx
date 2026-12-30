import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";

import { DutyFormPage } from "@/features/duties/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("newDuty") };
}

/** Where an admin or owner creates a duty, which stays stopped until a person starts it. */
export default function NewDutyRoute() {
  return <DutyFormPage />;
}
