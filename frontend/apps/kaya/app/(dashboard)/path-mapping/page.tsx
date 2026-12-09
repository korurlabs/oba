import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { PathMappingPage } from "@/features/path-mappings/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("pathMapping") };
}

/** How every source in .agents/ reaches each provider; the scope and the filters live in the URL. */
export default function PathMappingRoute() {
  return (
    <Suspense>
      <PathMappingPage />
    </Suspense>
  );
}
