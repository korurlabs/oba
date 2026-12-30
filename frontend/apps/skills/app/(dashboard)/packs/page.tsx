import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { PacksPage } from "@/features/packs/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("packs") };
}

/** The organization's packs, their repositories and versions; the selected pack lives in the URL. */
export default function PacksRoute() {
  return (
    <Suspense>
      <PacksPage />
    </Suspense>
  );
}
