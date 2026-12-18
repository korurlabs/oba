/** Endpoints Otak calls; the current user (`/users/me`) lives in `@oba/shared`. */
export const API_ROUTES = {
  relations: {
    list: "/otak/relations",
    battlefield: "/otak/battlefield",
    ownerCandidates: "/otak/relations/owner-candidates",
    detail: (relationId: string) => `/otak/relations/${relationId}`,
    stage: (relationId: string) => `/otak/relations/${relationId}/stage`,
    type: (relationId: string) => `/otak/relations/${relationId}/type`,
    attachments: (relationId: string) => `/otak/relations/${relationId}/attachments`,
  },
  contacts: {
    list: (relationId: string) => `/otak/relations/${relationId}/contacts`,
    detail: (relationId: string, contactId: string) =>
      `/otak/relations/${relationId}/contacts/${contactId}`,
  },
  icps: {
    list: "/otak/icps",
    detail: (icpId: string) => `/otak/icps/${icpId}`,
  },
  mailTemplates: {
    list: "/otak/mail-templates",
    detail: (mailTemplateId: string) => `/otak/mail-templates/${mailTemplateId}`,
  },
  documentTemplates: {
    list: "/document-templates",
    detail: (templateId: string) => `/document-templates/${templateId}`,
    files: (templateId: string) => `/document-templates/${templateId}/files`,
  },
  documents: {
    list: "/documents",
    upload: "/documents/files",
    detail: (documentId: string) => `/documents/${documentId}`,
    files: (documentId: string) => `/documents/${documentId}/files`,
    attachments: (documentId: string) => `/documents/${documentId}/attachments`,
    folder: (documentId: string) => `/documents/${documentId}/folder`,
  },
  documentFolders: {
    list: "/document-folders",
    detail: (folderId: string) => `/document-folders/${folderId}`,
    parent: (folderId: string) => `/document-folders/${folderId}/parent`,
  },
  legalEntities: {
    list: "/legal-entities",
  },
  outreaches: {
    list: "/otak/outreaches",
    detail: (outreachId: string) => `/otak/outreaches/${outreachId}`,
    send: (outreachId: string) => `/otak/outreaches/${outreachId}/send`,
    complete: (outreachId: string) => `/otak/outreaches/${outreachId}/complete`,
    testSends: (outreachId: string) => `/otak/outreaches/${outreachId}/test-sends`,
  },
  mailSenders: {
    list: "/otak/mail-senders",
    detail: (mailSenderId: string) => `/otak/mail-senders/${mailSenderId}`,
  },
  organizationMembers: {
    list: (organizationId: string) => `/organizations/${organizationId}/members`,
  },
  events: {
    list: "/otak/events",
    detail: (eventId: string) => `/otak/events/${eventId}`,
  },
  campaigns: {
    list: "/otak/campaigns",
    detail: (campaignId: string) => `/otak/campaigns/${campaignId}`,
    contents: (campaignId: string) => `/otak/campaigns/${campaignId}/contents`,
    content: (campaignId: string, contentId: string) =>
      `/otak/campaigns/${campaignId}/contents/${contentId}`,
  },
} as const;
