/**
 * Backend route constants for documents and the legal entities that issue
 * them. Drive manages the document library and Otak attaches document
 * snapshots to mails, so both apps call these endpoints through the shared
 * document feature.
 */
export const DOCUMENT_ROUTES = {
  documents: {
    list: "/documents",
    upload: "/documents/files",
    detail: (documentId: string) => `/documents/${documentId}`,
    files: (documentId: string) => `/documents/${documentId}/files`,
    attachments: (documentId: string) => `/documents/${documentId}/attachments`,
    folder: (documentId: string) => `/documents/${documentId}/folder`,
    editor: (documentId: string) => `/documents/${documentId}/editor`,
  },
  legalEntities: {
    list: "/legal-entities",
  },
} as const;
