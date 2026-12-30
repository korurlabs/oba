import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { ConventionDetail } from "@/features/conventions/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("newConvention") };
}

/** A new convention doc, in the viewer's open draft. */
export default function NewConventionDocRoute() {
  return (
    <Suspense>
      <ConventionDetail path={null} />
    </Suspense>
  );
}
