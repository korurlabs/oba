"use client";

import { parseAsInteger, parseAsString, parseAsStringEnum, useQueryStates } from "nuqs";
import type { Values } from "nuqs";

import { AgentRunKindSchema, AgentRunStateSchema } from "../schemas";

/** The run list's filters, kept in the URL so a filtered list can be reloaded and shared. */
export const agentRunFilterParams = {
  agentUserId: parseAsString,
  state: parseAsStringEnum(AgentRunStateSchema.options),
  kind: parseAsStringEnum(AgentRunKindSchema.options),
  page: parseAsInteger.withDefault(1),
};

export type AgentRunFilterParams = Values<typeof agentRunFilterParams>;

export function useAgentRunFilterParams() {
  return useQueryStates(agentRunFilterParams);
}
