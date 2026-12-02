import type { Metadata } from "next";

import { TicketRuns } from "@/features/agent-runs/components";

export const metadata: Metadata = {
  title: "Agent runs",
};

/** The agent runs of one Kazan ticket, addressed by its board and ticket ids as Kazan links them. */
export default async function TicketRunsRoute({
  params,
}: {
  params: Promise<{ boardId: string; ticketId: string }>;
}) {
  const { boardId, ticketId } = await params;
  return <TicketRuns boardId={boardId} ticketId={ticketId} />;
}
