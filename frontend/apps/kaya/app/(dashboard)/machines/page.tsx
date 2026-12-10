import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { MachinesPage } from "@/features/machines/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("machines") };
}

/** The organization's machines with their usage; the status filter lives in the URL. */
export default function MachinesRoute() {
  return (
    <Suspense>
      <MachinesPage />
    </Suspense>
  );
}
