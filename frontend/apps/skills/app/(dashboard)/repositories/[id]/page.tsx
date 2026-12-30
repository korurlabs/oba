import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";

import { RepositoryDetail } from "@/features/repositories/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("repository") };
}

/** One repository: what Skills delivers to it, its releases, sessions, plans and lessons. */
export default async function RepositoryRoute({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <RepositoryDetail repositoryId={id} />;
}
