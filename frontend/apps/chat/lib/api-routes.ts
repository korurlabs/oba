/**
 * Endpoints only Chat calls: spaces, channels, messages, direct conversations,
 * threads and voice, the organization's groups (for space access), and the handshake ticket of the realtime session. The
 * current user (`/users/me`) lives in `@oba/shared`.
 */
export const API_ROUTES = {
  chat: {
    channels: "/chat/channels",
    channel: (channelId: string) => `/chat/channels/${channelId}`,
    channelMembers: (channelId: string) => `/chat/channels/${channelId}/members`,
    channelMember: (channelId: string, userId: string) =>
      `/chat/channels/${channelId}/members/${userId}`,
    spaces: "/chat/spaces",
    space: (spaceId: string) => `/chat/spaces/${spaceId}`,
    spacesOrder: "/chat/spaces/order",
    spaceLayout: (spaceId: string) => `/chat/spaces/${spaceId}/layout`,
    spaceMembers: (spaceId: string) => `/chat/spaces/${spaceId}/members`,
    spaceMember: (spaceId: string, userId: string) => `/chat/spaces/${spaceId}/members/${userId}`,
    spaceOrganizationGroups: (spaceId: string) => `/chat/spaces/${spaceId}/organization-groups`,
    spaceOrganizationGroup: (spaceId: string, groupId: string) =>
      `/chat/spaces/${spaceId}/organization-groups/${groupId}`,
    spaceGroups: (spaceId: string) => `/chat/spaces/${spaceId}/groups`,
    spaceGroup: (spaceGroupId: string) => `/chat/groups/${spaceGroupId}`,
    messages: "/chat/messages",
    message: (messageId: string) => `/chat/messages/${messageId}`,
    reactions: (messageId: string) => `/chat/messages/${messageId}/reactions`,
    pin: (messageId: string) => `/chat/messages/${messageId}/pin`,
    pins: "/chat/pins",
    search: "/chat/search",
    members: "/chat/members",
    unread: "/chat/unread",
    readState: "/chat/read-state",
    direct: "/chat/direct",
    directConversation: (channelId: string) => `/chat/direct/${channelId}`,
    directGroups: "/chat/direct/groups",
    directMembers: (channelId: string) => `/chat/direct/${channelId}/members`,
    directMember: (channelId: string, userId: string) =>
      `/chat/direct/${channelId}/members/${userId}`,
    directMembership: (channelId: string) => `/chat/direct/${channelId}/membership`,
    forward: (messageId: string) => `/chat/messages/${messageId}/forward`,
    readReceipts: "/chat/read-receipts",
    threads: "/chat/threads",
    thread: (threadId: string) => `/chat/threads/${threadId}`,
    threadMessages: (threadId: string) => `/chat/threads/${threadId}/messages`,
    threadMembership: (threadId: string) => `/chat/threads/${threadId}/membership`,
    threadStatus: (threadId: string) => `/chat/threads/${threadId}/status`,
    voiceToken: (channelId: string) => `/chat/voice/channels/${channelId}/token`,
    voiceParticipants: "/chat/voice/participants",
  },
  organizationGroups: (organizationId: string) => `/organizations/${organizationId}/groups`,
  realtime: {
    tickets: "/realtime/tickets",
  },
} as const;
