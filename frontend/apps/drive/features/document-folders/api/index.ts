import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@oba/shared/schema";
import { DOCUMENT_ROUTES } from "@oba/shared/features/documents/constants/api-routes";
import type { DocumentDetail } from "@oba/shared/features/documents/schemas";
import type {
  DocumentFolder,
  DocumentFolderAssignRequest,
  DocumentFolderCreateRequest,
  DocumentFolderMoveRequest,
  DocumentFolderRenameRequest,
} from "../schemas";

/** Every folder of the organization, flat and by name; unpaged. Needs Drive access. */
export async function listDocumentFolders() {
  const res = await api.get<ApiResponse<DocumentFolder[]>>(API_ROUTES.documentFolders.list);
  return res.data;
}

/**
 * Creates a folder. A parent that is gone answers `DOC_NOT_003`; a name a
 * sibling already has, case ignored, `DOC_STA_003`.
 */
export async function createDocumentFolder(data: DocumentFolderCreateRequest) {
  const res = await api.post<ApiResponse<DocumentFolder>>(API_ROUTES.documentFolders.list, data);
  return res.data;
}

/** Renames a folder. A name another sibling has answers `DOC_STA_003`. */
export async function renameDocumentFolder(folderId: string, data: DocumentFolderRenameRequest) {
  const res = await api.put<ApiResponse<DocumentFolder>>(
    API_ROUTES.documentFolders.detail(folderId),
    data
  );
  return res.data;
}

/**
 * Moves a folder with its subtree under a new parent, or to the root. A parent
 * that is the folder itself or inside its subtree answers `DOC_VAL_006`; a
 * name taken under the new parent `DOC_STA_003`.
 */
export async function moveDocumentFolder(folderId: string, data: DocumentFolderMoveRequest) {
  const res = await api.patch<ApiResponse<DocumentFolder>>(
    API_ROUTES.documentFolders.parent(folderId),
    data
  );
  return res.data;
}

/** Deletes an empty folder; one that holds a subfolder or a document answers `DOC_STA_004`. */
export async function deleteDocumentFolder(folderId: string): Promise<void> {
  await api.delete(API_ROUTES.documentFolders.detail(folderId));
}

/**
 * Files a document in a folder, or at the root. Needs write access to the
 * document's relation; a folder that is gone answers `DOC_NOT_003`.
 */
export async function assignDocumentFolder(documentId: string, data: DocumentFolderAssignRequest) {
  const res = await api.patch<ApiResponse<DocumentDetail>>(
    DOCUMENT_ROUTES.documents.folder(documentId),
    data
  );
  return res.data;
}
