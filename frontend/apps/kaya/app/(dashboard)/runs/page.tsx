import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";

import { RunsPage } from "@/features/agent-runs/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("runs") };
}

export default function RunsRoute() {
  return <RunsPage />;
}
