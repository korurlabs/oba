/** The agent runs of one ticket of a Kazan board. */
function agentRunsPath(boardId: string, ticketId: string): string {
  return `/kaya/runs/boards/${encodeURIComponent(boardId)}/tickets/${encodeURIComponent(ticketId)}`;
}

/**
 * API paths, relative to the API origin of the run-time config (`API_BASE_URL`).
 * Kaya's own endpoints sit under `/kaya`; the user, the organizations, their
 * members and their agents belong to the platform and keep its paths.
 */
export const API_ROUTES = {
  users: {
    me: "/users/me",
  },
  organizations: {
    members: (organizationId: string) =>
      `/organizations/${encodeURIComponent(organizationId)}/members`,
    agents: (organizationId: string) =>
      `/organizations/${encodeURIComponent(organizationId)}/agents`,
    appAccess: (organizationId: string) =>
      `/organizations/${encodeURIComponent(organizationId)}/app-grants/app-access`,
  },
  sessions: {
    list: "/kaya/sessions",
    filters: "/kaya/sessions/filters",
    detail: (sessionId: string) => `/kaya/sessions/${encodeURIComponent(sessionId)}`,
    events: (sessionId: string) => `/kaya/sessions/${encodeURIComponent(sessionId)}/events`,
    handoffs: (sessionId: string) => `/kaya/sessions/${encodeURIComponent(sessionId)}/handoffs`,
    links: (sessionId: string) => `/kaya/sessions/${encodeURIComponent(sessionId)}/links`,
    link: (sessionId: string, linkId: string) =>
      `/kaya/sessions/${encodeURIComponent(sessionId)}/links/${encodeURIComponent(linkId)}`,
  },
  plans: {
    list: "/kaya/plans",
    filters: "/kaya/plans/filters",
    detail: (planId: string) => `/kaya/plans/${encodeURIComponent(planId)}`,
    version: (planId: string, number: number) =>
      `/kaya/plans/${encodeURIComponent(planId)}/versions/${number}`,
    diff: (planId: string, number: number) =>
      `/kaya/plans/${encodeURIComponent(planId)}/versions/${number}/diff`,
    feedback: (planId: string) => `/kaya/plans/${encodeURIComponent(planId)}/feedback`,
    feedbackItem: (planId: string, feedbackId: string) =>
      `/kaya/plans/${encodeURIComponent(planId)}/feedback/${encodeURIComponent(feedbackId)}`,
  },
  agentRuns: {
    /** Every run of the organization, or of the agents the caller owns. */
    list: "/kaya/runs",
    /** The agent work of one ticket; every write of a run sits below it. */
    ticket: (boardId: string, ticketId: string) => agentRunsPath(boardId, ticketId),
    start: (boardId: string, ticketId: string) => `${agentRunsPath(boardId, ticketId)}/start`,
    retry: (boardId: string, ticketId: string) => `${agentRunsPath(boardId, ticketId)}/retry`,
    cancel: (boardId: string, ticketId: string, runId: string) =>
      `${agentRunsPath(boardId, ticketId)}/${encodeURIComponent(runId)}/cancel`,
  },
  lessons: {
    list: "/kaya/lessons",
    filters: "/kaya/lessons/filters",
    detail: (lessonId: string) => `/kaya/lessons/${encodeURIComponent(lessonId)}`,
    decision: (lessonId: string) => `/kaya/lessons/${encodeURIComponent(lessonId)}/decision`,
  },
  duties: {
    list: "/kaya/duties",
    detail: (dutyId: string) => `/kaya/duties/${encodeURIComponent(dutyId)}`,
    start: (dutyId: string) => `/kaya/duties/${encodeURIComponent(dutyId)}/start`,
    stop: (dutyId: string) => `/kaya/duties/${encodeURIComponent(dutyId)}/stop`,
    journal: (dutyId: string) => `/kaya/duties/${encodeURIComponent(dutyId)}/journal`,
  },
  stream: "/kaya/stream",
  repositories: {
    list: "/kaya/repositories",
    detail: (id: string) => `/kaya/repositories/${encodeURIComponent(id)}`,
  },
  accounts: {
    list: "/kaya/accounts",
    detail: (id: string) => `/kaya/accounts/${encodeURIComponent(id)}`,
  },
  machines: {
    list: "/kaya/machines",
    detail: (id: string) => `/kaya/machines/${encodeURIComponent(id)}`,
    token: (id: string) => `/kaya/machines/${encodeURIComponent(id)}/token`,
  },
  packs: {
    list: "/kaya/packs",
    detail: (packId: string) => `/kaya/packs/${encodeURIComponent(packId)}`,
    effective: (packId: string) => `/kaya/packs/${encodeURIComponent(packId)}/effective`,
  },
  repositoryPacks: {
    list: (repositoryId: string) => `/kaya/repositories/${encodeURIComponent(repositoryId)}/packs`,
  },
  releases: {
    list: (repositoryId: string) =>
      `/kaya/repositories/${encodeURIComponent(repositoryId)}/releases`,
    detail: (repositoryId: string, number: number) =>
      `/kaya/repositories/${encodeURIComponent(repositoryId)}/releases/${number}`,
  },
  versions: {
    list: "/kaya/versions",
    detail: (id: string) => `/kaya/versions/${encodeURIComponent(id)}`,
    file: (id: string) => `/kaya/versions/${encodeURIComponent(id)}/file`,
    diff: (id: string) => `/kaya/versions/${encodeURIComponent(id)}/diff`,
    restore: (id: string) => `/kaya/versions/${encodeURIComponent(id)}/restore`,
  },
  drafts: {
    create: "/kaya/drafts",
    detail: (id: string) => `/kaya/drafts/${encodeURIComponent(id)}`,
    files: (id: string) => `/kaya/drafts/${encodeURIComponent(id)}/files`,
    rebase: (id: string) => `/kaya/drafts/${encodeURIComponent(id)}/rebase`,
    overrides: (id: string) => `/kaya/drafts/${encodeURIComponent(id)}/overrides`,
  },
  changes: {
    list: "/kaya/changes",
    detail: (versionId: string) => `/kaya/changes/${encodeURIComponent(versionId)}`,
    submit: (versionId: string) => `/kaya/changes/${encodeURIComponent(versionId)}/submit`,
    reviews: (versionId: string) => `/kaya/changes/${encodeURIComponent(versionId)}/reviews`,
    history: "/kaya/changes/history",
  },
  links: {
    list: "/kaya/links",
    dependencies: "/kaya/links/dependencies",
  },
  rules: {
    list: "/kaya/rules",
  },
  agentsFiles: {
    list: "/kaya/agents-files",
  },
  roles: {
    list: "/kaya/roles",
  },
  subagents: {
    list: "/kaya/subagents",
  },
  workflows: {
    list: "/kaya/workflows",
    detail: (id: string) => `/kaya/workflows/${encodeURIComponent(id)}`,
  },
  templates: {
    list: "/kaya/templates",
  },
  hooks: {
    list: "/kaya/hooks",
  },
  guardrails: {
    list: "/kaya/guardrails",
    detail: (id: string) => `/kaya/guardrails/${encodeURIComponent(id)}`,
  },
  conventions: {
    list: "/kaya/conventions",
  },
  skills: {
    list: "/kaya/skills",
  },
  pathMappings: {
    comparison: "/kaya/path-mappings/comparison",
  },
} as const;
