import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { ChangesPage } from "@/features/changes/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("changes") };
}

/** The organization's config changes; the filters live in the URL, which needs a Suspense boundary. */
export default function ChangesRoute() {
  return (
    <Suspense>
      <ChangesPage />
    </Suspense>
  );
}
