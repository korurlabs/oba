import type { FilterCategory, FilterOption } from "@oba/ui/sky/filter-popover";

import { withChosen } from "@/components/common/list-parts";

import type { AgentRunFilterParams } from "../hooks/use-agent-run-filter-params";
import { AGENT_RUNS_PAGE_SIZE } from "../hooks/use-agent-runs";
import {
  AgentRunKindSchema,
  AgentRunStateSchema,
  type AgentRunKind,
  type AgentRunListResponse,
  type AgentRunQueryRequest,
  type AgentRunState,
} from "../schemas";
import { runAgentName, type AgentRunsTranslator } from "./agent-run-data";

/** Every filter of the run list back to the whole list. */
export const NO_RUN_FILTERS: Partial<AgentRunFilterParams> = {
  agentUserId: null,
  state: null,
  kind: null,
};

/** The URL filters as the list request; an unknown page falls back to the first. */
export function toAgentRunQuery(filters: AgentRunFilterParams): AgentRunQueryRequest {
  const query: AgentRunQueryRequest = {
    page: Math.max(1, filters.page),
    amount: AGENT_RUNS_PAGE_SIZE,
  };
  if (filters.agentUserId !== null && filters.agentUserId !== "") {
    query.agentUserId = filters.agentUserId;
  }
  if (filters.state !== null) query.state = filters.state;
  if (filters.kind !== null) query.kind = filters.kind;
  return query;
}

export function hasActiveRunFilter(filters: AgentRunFilterParams): boolean {
  return filters.agentUserId !== null || filters.state !== null || filters.kind !== null;
}

/**
 * The agents the filter offers, by name: the organization's agents, which the
 * platform lists to an admin or owner only, and the agents of the runs on
 * screen, so a reader who owns an agent can pick it too.
 */
export function agentOptions(
  t: AgentRunsTranslator,
  agents: readonly { id: string; name: string }[],
  runs: readonly AgentRunListResponse[]
): FilterOption[] {
  const names = new Map<string, string>();
  for (const agent of agents) names.set(agent.id, agent.name);
  for (const run of runs) {
    if (!names.has(run.agentUserId)) names.set(run.agentUserId, runAgentName(t, run));
  }
  return [...names]
    .map(([value, label]: [string, string]) => ({ value, label }))
    .sort((a: FilterOption, b: FilterOption) => a.label.localeCompare(b.label));
}

/** The run list's filter categories: agent, state and kind. */
export function runFilterCategories(
  t: AgentRunsTranslator,
  filters: AgentRunFilterParams,
  onChange: (change: Partial<AgentRunFilterParams>) => void,
  agents: FilterOption[],
  agentsError: string | null
): FilterCategory[] {
  return [
    {
      key: "agentUserId",
      label: t("list.agent"),
      mode: "single",
      searchable: true,
      options: withChosen(agents, filters.agentUserId),
      error: agentsError,
      value: filters.agentUserId,
      onChange: (agentUserId: string | null) => onChange({ agentUserId }),
    },
    {
      key: "state",
      label: t("list.state"),
      mode: "single",
      options: AgentRunStateSchema.options.map((state: AgentRunState) => ({
        value: state,
        label: t(`state.${state}`),
      })),
      value: filters.state,
      onChange: (value: string | null) =>
        onChange({ state: value === null ? null : AgentRunStateSchema.parse(value) }),
    },
    {
      key: "kind",
      label: t("list.kind"),
      mode: "single",
      options: AgentRunKindSchema.options.map((kind: AgentRunKind) => ({
        value: kind,
        label: t(`kind.${kind}`),
      })),
      value: filters.kind,
      onChange: (value: string | null) =>
        onChange({ kind: value === null ? null : AgentRunKindSchema.parse(value) }),
    },
  ];
}
