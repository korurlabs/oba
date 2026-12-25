export const API_ROUTES = {
  boards: {
    list: "/kazan/boards",
    detail: (id: string) => `/kazan/boards/${id}`,
    related: (boardId: string) => `/kazan/boards/${boardId}/related`,
    addChildren: (boardId: string) => `/kazan/boards/${boardId}/children`,
  },
  boardMembers: {
    list: (boardId: string) => `/kazan/boards/${boardId}/members`,
    candidates: (boardId: string) => `/kazan/boards/${boardId}/members/candidates`,
    detail: (boardId: string, userId: string) => `/kazan/boards/${boardId}/members/${userId}`,
    specialties: (boardId: string, userId: string) =>
      `/kazan/boards/${boardId}/members/${userId}/specialties`,
  },
  tickets: {
    list: (boardId: string) => `/kazan/boards/${boardId}/tickets`,
    detail: (boardId: string, ticketId: string) => `/kazan/boards/${boardId}/tickets/${ticketId}`,
    status: (boardId: string, ticketId: string) =>
      `/kazan/boards/${boardId}/tickets/${ticketId}/status`,
    move: (boardId: string, ticketId: string) =>
      `/kazan/boards/${boardId}/tickets/${ticketId}/move`,
    order: (boardId: string, ticketId: string) =>
      `/kazan/boards/${boardId}/tickets/${ticketId}/order`,
    bulkMove: (boardId: string) => `/kazan/boards/${boardId}/tickets/bulk-move`,
    restore: (boardId: string, ticketId: string) =>
      `/kazan/boards/${boardId}/tickets/${ticketId}/restore`,
    comments: (boardId: string, ticketId: string) =>
      `/kazan/boards/${boardId}/tickets/${ticketId}/comments`,
    expirationReminders: (boardId: string, ticketId: string) =>
      `/kazan/boards/${boardId}/tickets/${ticketId}/expiration-reminders`,
    /** Agent work belongs to Kaya, so its path does too. */
    startAgent: (boardId: string, ticketId: string) =>
      `/kaya/runs/boards/${boardId}/tickets/${ticketId}/start`,
  },
  sprints: {
    list: (boardId: string) => `/kazan/boards/${boardId}/sprints`,
    detail: (boardId: string, sprintId: string) => `/kazan/boards/${boardId}/sprints/${sprintId}`,
    current: (boardId: string) => `/kazan/boards/${boardId}/sprints/current`,
    childBoards: (boardId: string) => `/kazan/boards/${boardId}/sprints/child-boards`,
    start: (boardId: string, sprintId: string) =>
      `/kazan/boards/${boardId}/sprints/${sprintId}/start`,
    startPreview: (boardId: string, sprintId: string) =>
      `/kazan/boards/${boardId}/sprints/${sprintId}/start-preview`,
    complete: (boardId: string, sprintId: string) =>
      `/kazan/boards/${boardId}/sprints/${sprintId}/complete`,
    link: (boardId: string, sprintId: string) =>
      `/kazan/boards/${boardId}/sprints/${sprintId}/link`,
    bulkLink: (boardId: string, sprintId: string) =>
      `/kazan/boards/${boardId}/sprints/${sprintId}/bulk-link`,
    unlink: (boardId: string, sprintId: string) =>
      `/kazan/boards/${boardId}/sprints/${sprintId}/unlink`,
    series: (boardId: string, sprintId: string) =>
      `/kazan/boards/${boardId}/sprints/${sprintId}/series`,
  },
  milestones: {
    list: (boardId: string) => `/kazan/boards/${boardId}/milestones`,
    detail: (boardId: string, milestoneId: string) =>
      `/kazan/boards/${boardId}/milestones/${milestoneId}`,
    close: (boardId: string, milestoneId: string) =>
      `/kazan/boards/${boardId}/milestones/${milestoneId}/close`,
    reopen: (boardId: string, milestoneId: string) =>
      `/kazan/boards/${boardId}/milestones/${milestoneId}/reopen`,
    link: (boardId: string, milestoneId: string) =>
      `/kazan/boards/${boardId}/milestones/${milestoneId}/link`,
    unlink: (boardId: string, milestoneId: string) =>
      `/kazan/boards/${boardId}/milestones/${milestoneId}/unlink`,
    restore: (boardId: string, milestoneId: string) =>
      `/kazan/boards/${boardId}/milestones/${milestoneId}/restore`,
    dependency: (boardId: string, milestoneId: string, dependsOnId: string) =>
      `/kazan/boards/${boardId}/milestones/${milestoneId}/dependencies/${dependsOnId}`,
  },
  roadmap: (boardId: string) => `/kazan/boards/${boardId}/roadmap`,
  labels: {
    list: (boardId: string) => `/kazan/boards/${boardId}/labels`,
    detail: (boardId: string, labelId: string) => `/kazan/boards/${boardId}/labels/${labelId}`,
  },
  backlog: {
    detail: (boardId: string) => `/kazan/boards/${boardId}/backlog`,
    addTicket: (boardId: string, ticketId: string) =>
      `/kazan/boards/${boardId}/backlog/tickets/${ticketId}`,
  },
  projects: {
    list: (boardId: string) => `/kazan/boards/${boardId}/projects`,
    detail: (boardId: string, projectId: string) =>
      `/kazan/boards/${boardId}/projects/${projectId}`,
  },
  ai: {
    available: (boardId: string) => `/kazan/boards/${boardId}/ai/available`,
    analyze: (boardId: string) => `/kazan/boards/${boardId}/ai/analyze`,
    createFromSuggestions: (boardId: string) =>
      `/kazan/boards/${boardId}/ai/create-from-suggestions`,
  },
  alertRoutes: {
    list: "/kazan/alert-routes",
    detail: (routeId: string) => `/kazan/alert-routes/${routeId}`,
  },
  compliance: {
    current: "/kazan/compliance",
    trend: "/kazan/compliance/trend",
    controls: "/kazan/compliance/controls",
    controlDetail: (controlId: string) => `/kazan/compliance/controls/${controlId}`,
    controlOutcome: (controlId: string) => `/kazan/compliance/controls/${controlId}/outcome`,
    controlStatus: (controlId: string) => `/kazan/compliance/controls/${controlId}/status`,
    frameworks: "/kazan/compliance/frameworks",
    requirements: "/kazan/compliance/requirements",
    requirementApplicability: (requirementId: string) =>
      `/kazan/compliance/requirements/${requirementId}/applicability`,
    assets: "/kazan/compliance/assets",
    assetDetail: (assetId: string) => `/kazan/compliance/assets/${assetId}`,
    assetReview: "/kazan/compliance/assets/review",
    assetSupplierCandidates: "/kazan/compliance/assets/supplier-candidates",
    discoverySources: "/kazan/compliance/discovery/sources",
    discoverySync: "/kazan/compliance/discovery/sync",
    risks: "/kazan/compliance/risks",
    riskDetail: (riskId: string) => `/kazan/compliance/risks/${riskId}`,
    riskReviews: (riskId: string) => `/kazan/compliance/risks/${riskId}/reviews`,
    riskApproval: (riskId: string) => `/kazan/compliance/risks/${riskId}/approval`,
    policies: "/kazan/compliance/policies",
    policyDetail: (policyId: string) => `/kazan/compliance/policies/${policyId}`,
    evidence: "/kazan/compliance/evidence",
    evidenceDetail: (evidenceId: string) => `/kazan/compliance/evidence/${evidenceId}`,
  },
  vulnerabilities: {
    list: "/kazan/vulnerabilities",
    detail: (vulnerabilityId: string) => `/kazan/vulnerabilities/${vulnerabilityId}`,
    status: (vulnerabilityId: string) => `/kazan/vulnerabilities/${vulnerabilityId}/status`,
  },
  runbooks: {
    list: "/kazan/runbooks",
    detail: (runbookId: string) => `/kazan/runbooks/${runbookId}`,
  },
  playbooks: {
    list: "/kazan/playbooks",
    detail: (playbookId: string) => `/kazan/playbooks/${playbookId}`,
  },
  backups: {
    sources: "/kazan/backup-sources",
    source: (sourceId: string) => `/kazan/backup-sources/${sourceId}`,
    sourceSync: (sourceId: string) => `/kazan/backup-sources/${sourceId}/sync`,
    runs: "/kazan/backup-runs",
    /** Follows an Azure Backup vault; admins only. */
    vaults: "/kazan/backup-vaults",
    /** Served by the API itself, not under /kazan; admins only. */
    azureConnections: "/azure/connections",
  },
  allTickets: {
    /** Filters: `search` (partial), `key` and `keys` (exact, at most 100 keys), and the rest. */
    list: "/kazan/tickets",
  },
  updates: {
    list: "/kazan/updates",
    preview: "/kazan/updates/preview",
    detail: (updateId: string) => `/kazan/updates/${updateId}`,
    previewEdit: (updateId: string) => `/kazan/updates/${updateId}/preview`,
    missing: "/kazan/updates/missing",
  },
  github: {
    repositories: "/kazan/github/repositories",
    pullRequests: (githubRepositoryId: number) =>
      `/kazan/github/repositories/${githubRepositoryId}/pull-requests`,
    pullRequest: (githubRepositoryId: number, number: number) =>
      `/kazan/github/repositories/${githubRepositoryId}/pull-requests/${number}`,
    contributors: (githubRepositoryId: number) =>
      `/kazan/github/repositories/${githubRepositoryId}/contributors`,
  },
  pullRequestShares: {
    list: "/kazan/pull-request-shares",
    detail: (shareId: string) => `/kazan/pull-request-shares/${shareId}`,
    approval: (shareId: string) => `/kazan/pull-request-shares/${shareId}/approval`,
  },
  pullRequestApprovals: {
    list: "/kazan/pull-request-approvals",
  },
  chat: {
    channels: "/kazan/chat/channels",
    channel: (channelId: string) => `/kazan/chat/channels/${channelId}`,
    channelMembers: (channelId: string) => `/kazan/chat/channels/${channelId}/members`,
    channelMember: (channelId: string, userId: string) =>
      `/kazan/chat/channels/${channelId}/members/${userId}`,
    messages: "/kazan/chat/messages",
    message: (messageId: string) => `/kazan/chat/messages/${messageId}`,
    reactions: (messageId: string) => `/kazan/chat/messages/${messageId}/reactions`,
    pin: (messageId: string) => `/kazan/chat/messages/${messageId}/pin`,
    pins: "/kazan/chat/pins",
    search: "/kazan/chat/search",
    members: "/kazan/chat/members",
    unread: "/kazan/chat/unread",
    readState: "/kazan/chat/read-state",
    direct: "/kazan/chat/direct",
    directConversation: (channelId: string) => `/kazan/chat/direct/${channelId}`,
    directGroups: "/kazan/chat/direct/groups",
    directMembers: (channelId: string) => `/kazan/chat/direct/${channelId}/members`,
    directMember: (channelId: string, userId: string) =>
      `/kazan/chat/direct/${channelId}/members/${userId}`,
    directMembership: (channelId: string) => `/kazan/chat/direct/${channelId}/membership`,
    forward: (messageId: string) => `/kazan/chat/messages/${messageId}/forward`,
    readReceipts: "/kazan/chat/read-receipts",
    threads: "/kazan/chat/threads",
    thread: (threadId: string) => `/kazan/chat/threads/${threadId}`,
    threadMessages: (threadId: string) => `/kazan/chat/threads/${threadId}/messages`,
    threadMembership: (threadId: string) => `/kazan/chat/threads/${threadId}/membership`,
    threadStatus: (threadId: string) => `/kazan/chat/threads/${threadId}/status`,
    voiceToken: (channelId: string) => `/kazan/chat/voice/channels/${channelId}/token`,
    voiceParticipants: "/kazan/chat/voice/participants",
  },
  users: {
    list: "/users",
  },
  organizationMembers: {
    list: (organizationId: string) => `/organizations/${organizationId}/members`,
  },
  realtime: {
    tickets: "/realtime/tickets",
  },
  home: {
    summary: "/kazan/home/summary",
    staleBacklog: "/kazan/home/stale-backlog",
    leaderboard: "/kazan/home/leaderboard",
    sprint: "/kazan/home/sprint",
    deadlines: "/kazan/home/deadlines",
  },
} as const;
