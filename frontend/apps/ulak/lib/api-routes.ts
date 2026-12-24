/** Platform endpoints Ulak calls; the current user (`/users/me`) lives in `@oba/shared`. */
export const API_ROUTES = {
  organizations: {
    detail: (id: string) => `/organizations/${id}`,
    emailPolicy: (id: string) => `/organizations/${id}/email-policy`,
  },
  organizationMembers: {
    list: (orgId: string) => `/organizations/${orgId}/members`,
    detail: (orgId: string, userId: string) =>
      `/organizations/${orgId}/members/${userId}`,
    role: (orgId: string, userId: string) =>
      `/organizations/${orgId}/members/${userId}/role`,
    status: (orgId: string, userId: string) =>
      `/organizations/${orgId}/members/${userId}/status`,
    githubLogin: (orgId: string, userId: string) =>
      `/organizations/${orgId}/members/${userId}/github-login`,
  },
  organizationGroups: {
    list: (orgId: string) => `/organizations/${orgId}/groups`,
    detail: (orgId: string, groupId: string) =>
      `/organizations/${orgId}/groups/${groupId}`,
    members: (orgId: string, groupId: string) =>
      `/organizations/${orgId}/groups/${groupId}/members`,
    member: (orgId: string, groupId: string, userId: string) =>
      `/organizations/${orgId}/groups/${groupId}/members/${userId}`,
  },
  appGrants: {
    list: (orgId: string) => `/organizations/${orgId}/app-grants`,
    detail: (orgId: string, grantId: string) =>
      `/organizations/${orgId}/app-grants/${grantId}`,
    appAccess: (orgId: string) =>
      `/organizations/${orgId}/app-grants/app-access`,
  },
  agents: {
    list: (orgId: string) => `/organizations/${orgId}/agents`,
    options: (orgId: string) => `/organizations/${orgId}/agents/options`,
    detail: (orgId: string, agentId: string) =>
      `/organizations/${orgId}/agents/${agentId}`,
    status: (orgId: string, agentId: string) =>
      `/organizations/${orgId}/agents/${agentId}/status`,
    token: (orgId: string, agentId: string) =>
      `/organizations/${orgId}/agents/${agentId}/token`,
    routine: (orgId: string, agentId: string) =>
      `/organizations/${orgId}/agents/${agentId}/routine`,
  },
  legalEntities: {
    list: "/legal-entities",
    detail: (legalEntityId: string) => `/legal-entities/${legalEntityId}`,
  },
  devices: {
    list: "/devices",
    detail: (deviceId: string) => `/devices/${deviceId}`,
    commands: (deviceId: string) => `/devices/${deviceId}/commands`,
    profiles: (deviceId: string) => `/devices/${deviceId}/profiles`,
    findings: "/devices/findings",
    deviceFindings: (deviceId: string) => `/devices/${deviceId}/findings`,
    commandsRefresh: (deviceId: string) => `/devices/${deviceId}/commands/refresh`,
    owner: (deviceId: string) => `/devices/${deviceId}/owner`,
    lock: (deviceId: string) => `/devices/${deviceId}/lock`,
    erase: (deviceId: string) => `/devices/${deviceId}/erase`,
    retire: (deviceId: string) => `/devices/${deviceId}/retire`,
    fileVaultKeyReveal: (deviceId: string) => `/devices/${deviceId}/filevault-key/reveal`,
    baseline: "/device-baseline",
  },
  invitations: {
    list: "/invitations",
    detail: (invitationId: string) => `/invitations/${invitationId}`,
  },
  azureConnections: {
    list: "/azure/connections",
    detail: (connectionId: string) => `/azure/connections/${connectionId}`,
    verify: (connectionId: string) => `/azure/connections/${connectionId}/verify`,
  },
  appleConnections: {
    list: "/apple/connections",
    detail: (connectionId: string) => `/apple/connections/${connectionId}`,
    abmCertificate: (connectionId: string) => `/apple/connections/${connectionId}/abm-certificate`,
    abmToken: (connectionId: string) => `/apple/connections/${connectionId}/abm-token`,
    apnsRequest: (connectionId: string) => `/apple/connections/${connectionId}/apns-request`,
    apnsCertificate: (connectionId: string) =>
      `/apple/connections/${connectionId}/apns-certificate`,
  },
  cloudflareConnections: {
    list: "/cloudflare/connections",
    detail: (connectionId: string) => `/cloudflare/connections/${connectionId}`,
  },
  organizationKeySequences: {
    list: (orgId: string) => `/organizations/${orgId}/key-sequences`,
  },
} as const;
