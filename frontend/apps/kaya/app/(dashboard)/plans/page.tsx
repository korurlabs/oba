import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { PlansPage } from "@/features/plans/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("plans") };
}

/** The organization's plans; the filters live in the URL, which needs a Suspense boundary. */
export default function PlansRoute() {
  return (
    <Suspense>
      <PlansPage />
    </Suspense>
  );
}
