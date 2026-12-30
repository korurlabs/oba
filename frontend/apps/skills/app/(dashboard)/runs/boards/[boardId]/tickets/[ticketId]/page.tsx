import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";

import { TicketRuns } from "@/features/agent-runs/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("ticketRuns") };
}

/** The agent runs of one Kazan ticket, addressed by its board and ticket ids as Kazan links them. */
export default async function TicketRunsRoute({
  params,
}: {
  params: Promise<{ boardId: string; ticketId: string }>;
}) {
  const { boardId, ticketId } = await params;
  return <TicketRuns boardId={boardId} ticketId={ticketId} />;
}
