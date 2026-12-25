/**
 * Endpoints only Drive calls. Documents, legal entities and templates live in
 * the shared document features, the current user (`/users/me`) in `@oba/shared`.
 */
export const API_ROUTES = {
  documentFolders: {
    list: "/document-folders",
    detail: (folderId: string) => `/document-folders/${folderId}`,
    parent: (folderId: string) => `/document-folders/${folderId}/parent`,
  },
  // A document belongs to an Otak relation; Drive reads relations only to pick and name one.
  relations: {
    list: "/otak/relations",
    detail: (relationId: string) => `/otak/relations/${relationId}`,
  },
} as const;
