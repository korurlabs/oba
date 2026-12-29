import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { DutiesPage } from "@/features/duties/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("duties") };
}

/** The organization's duties; the page number lives in the URL, which needs a Suspense boundary. */
export default function DutiesRoute() {
  return (
    <Suspense>
      <DutiesPage />
    </Suspense>
  );
}
