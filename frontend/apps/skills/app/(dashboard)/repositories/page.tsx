import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { RepositoriesPage } from "@/features/repositories/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("repositories") };
}

/** The organization's repositories; the status filter lives in the URL. */
export default function RepositoriesRoute() {
  return (
    <Suspense>
      <RepositoriesPage />
    </Suspense>
  );
}
