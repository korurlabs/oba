import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { LessonsPage } from "@/features/lessons/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("lessons") };
}

/** The organization's lessons; the filters live in the URL, which needs a Suspense boundary. */
export default function LessonsRoute() {
  return (
    <Suspense>
      <LessonsPage />
    </Suspense>
  );
}
