/** The agent runs of one ticket of a Kazan board. */
function agentRunsPath(boardId: string, ticketId: string): string {
  return `/skills/runs/boards/${encodeURIComponent(boardId)}/tickets/${encodeURIComponent(ticketId)}`;
}

/**
 * API paths, relative to the API origin of the run-time config (`API_BASE_URL`).
 * Skills' own endpoints sit under `/skills`; the user, the organizations, their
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
    list: "/skills/sessions",
    filters: "/skills/sessions/filters",
    detail: (sessionId: string) => `/skills/sessions/${encodeURIComponent(sessionId)}`,
    events: (sessionId: string) => `/skills/sessions/${encodeURIComponent(sessionId)}/events`,
    handoffs: (sessionId: string) => `/skills/sessions/${encodeURIComponent(sessionId)}/handoffs`,
    links: (sessionId: string) => `/skills/sessions/${encodeURIComponent(sessionId)}/links`,
    link: (sessionId: string, linkId: string) =>
      `/skills/sessions/${encodeURIComponent(sessionId)}/links/${encodeURIComponent(linkId)}`,
  },
  plans: {
    list: "/skills/plans",
    filters: "/skills/plans/filters",
    detail: (planId: string) => `/skills/plans/${encodeURIComponent(planId)}`,
    version: (planId: string, number: number) =>
      `/skills/plans/${encodeURIComponent(planId)}/versions/${number}`,
    diff: (planId: string, number: number) =>
      `/skills/plans/${encodeURIComponent(planId)}/versions/${number}/diff`,
    feedback: (planId: string) => `/skills/plans/${encodeURIComponent(planId)}/feedback`,
    feedbackItem: (planId: string, feedbackId: string) =>
      `/skills/plans/${encodeURIComponent(planId)}/feedback/${encodeURIComponent(feedbackId)}`,
  },
  agentRuns: {
    /** Every run of the organization, or of the agents the caller owns. */
    list: "/skills/runs",
    /** The agent work of one ticket; every write of a run sits below it. */
    ticket: (boardId: string, ticketId: string) => agentRunsPath(boardId, ticketId),
    start: (boardId: string, ticketId: string) => `${agentRunsPath(boardId, ticketId)}/start`,
    retry: (boardId: string, ticketId: string) => `${agentRunsPath(boardId, ticketId)}/retry`,
    cancel: (boardId: string, ticketId: string, runId: string) =>
      `${agentRunsPath(boardId, ticketId)}/${encodeURIComponent(runId)}/cancel`,
  },
  lessons: {
    list: "/skills/lessons",
    filters: "/skills/lessons/filters",
    detail: (lessonId: string) => `/skills/lessons/${encodeURIComponent(lessonId)}`,
    decision: (lessonId: string) => `/skills/lessons/${encodeURIComponent(lessonId)}/decision`,
  },
  duties: {
    list: "/skills/duties",
    detail: (dutyId: string) => `/skills/duties/${encodeURIComponent(dutyId)}`,
    start: (dutyId: string) => `/skills/duties/${encodeURIComponent(dutyId)}/start`,
    stop: (dutyId: string) => `/skills/duties/${encodeURIComponent(dutyId)}/stop`,
    journal: (dutyId: string) => `/skills/duties/${encodeURIComponent(dutyId)}/journal`,
  },
  stream: "/skills/stream",
  repositories: {
    list: "/skills/repositories",
    detail: (id: string) => `/skills/repositories/${encodeURIComponent(id)}`,
  },
  accounts: {
    list: "/skills/accounts",
    detail: (id: string) => `/skills/accounts/${encodeURIComponent(id)}`,
  },
  machines: {
    list: "/skills/machines",
    detail: (id: string) => `/skills/machines/${encodeURIComponent(id)}`,
    token: (id: string) => `/skills/machines/${encodeURIComponent(id)}/token`,
  },
  packs: {
    list: "/skills/packs",
    detail: (packId: string) => `/skills/packs/${encodeURIComponent(packId)}`,
    effective: (packId: string) => `/skills/packs/${encodeURIComponent(packId)}/effective`,
  },
  repositoryPacks: {
    list: (repositoryId: string) => `/skills/repositories/${encodeURIComponent(repositoryId)}/packs`,
  },
  releases: {
    list: (repositoryId: string) =>
      `/skills/repositories/${encodeURIComponent(repositoryId)}/releases`,
    detail: (repositoryId: string, number: number) =>
      `/skills/repositories/${encodeURIComponent(repositoryId)}/releases/${number}`,
  },
  versions: {
    list: "/skills/versions",
    detail: (id: string) => `/skills/versions/${encodeURIComponent(id)}`,
    file: (id: string) => `/skills/versions/${encodeURIComponent(id)}/file`,
    diff: (id: string) => `/skills/versions/${encodeURIComponent(id)}/diff`,
    restore: (id: string) => `/skills/versions/${encodeURIComponent(id)}/restore`,
  },
  drafts: {
    create: "/skills/drafts",
    detail: (id: string) => `/skills/drafts/${encodeURIComponent(id)}`,
    files: (id: string) => `/skills/drafts/${encodeURIComponent(id)}/files`,
    rebase: (id: string) => `/skills/drafts/${encodeURIComponent(id)}/rebase`,
    overrides: (id: string) => `/skills/drafts/${encodeURIComponent(id)}/overrides`,
  },
  changes: {
    list: "/skills/changes",
    detail: (versionId: string) => `/skills/changes/${encodeURIComponent(versionId)}`,
    submit: (versionId: string) => `/skills/changes/${encodeURIComponent(versionId)}/submit`,
    reviews: (versionId: string) => `/skills/changes/${encodeURIComponent(versionId)}/reviews`,
    history: "/skills/changes/history",
  },
  links: {
    list: "/skills/links",
    dependencies: "/skills/links/dependencies",
  },
  rules: {
    list: "/skills/rules",
  },
  agentsFiles: {
    list: "/skills/agents-files",
  },
  roles: {
    list: "/skills/roles",
  },
  subagents: {
    list: "/skills/subagents",
  },
  workflows: {
    list: "/skills/workflows",
    detail: (id: string) => `/skills/workflows/${encodeURIComponent(id)}`,
  },
  templates: {
    list: "/skills/templates",
  },
  hooks: {
    list: "/skills/hooks",
  },
  guardrails: {
    list: "/skills/guardrails",
    detail: (id: string) => `/skills/guardrails/${encodeURIComponent(id)}`,
  },
  conventions: {
    list: "/skills/conventions",
  },
  skills: {
    list: "/skills/skills",
  },
  pathMappings: {
    comparison: "/skills/path-mappings/comparison",
  },
} as const;
