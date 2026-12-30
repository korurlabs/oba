"use client";

import { useAgents } from "@/features/machines/hooks/use-machines";
import { useMembers } from "@/features/members/hooks/use-members";
import { useIdentity } from "@/lib/identity/identity-context";

import type { PeopleLookup } from "../components/change-data";

/**
 * The names of the people and agents behind a change: its proposer and its
 * reviewers. The member list leaves agents out, so an ADMIN also reads the
 * agent list; anyone else cannot, and waits for the member list only.
 */
export function usePeopleLookup(): PeopleLookup & { error: unknown } {
  const { can } = useIdentity();
  const agentsReadable = can("ADMIN");
  const members = useMembers();
  const agents = useAgents({ enabled: agentsReadable });
  const membersDone = members.data !== undefined || members.error !== null;
  const agentsDone = !agentsReadable || agents.data !== undefined || agents.error !== null;
  const error = members.error ?? (agentsReadable ? agents.error : null);
  return {
    ready: membersDone && agentsDone,
    failed: error !== null,
    agentsKnown: agentsReadable && agents.data !== undefined,
    members: new Map(
      (members.data?.data ?? []).map((member) => [member.userId, member.displayName])
    ),
    agents: new Map((agents.data?.data ?? []).map((agent) => [agent.id, agent.name])),
    error,
  };
}
