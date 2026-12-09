import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";

import { SessionView } from "@/features/sessions/components/session-view";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("session") };
}

/** One session, addressed by its Claude Code session id. */
export default async function SessionPage({ params }: { params: Promise<{ sessionId: string }> }) {
  const { sessionId } = await params;
  return <SessionView sessionId={sessionId} />;
}
