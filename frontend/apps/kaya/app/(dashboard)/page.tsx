import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { SessionWall, WallLoading } from "@/features/sessions/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("sessions") };
}

/** The wall of the organization's sessions; its filters are read from the URL in the browser. */
export default function SessionsPage() {
  return (
    <Suspense fallback={<WallLoading />}>
      <SessionWall />
    </Suspense>
  );
}
