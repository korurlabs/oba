import { api } from "../../../api/client";
import { DOCUMENT_ROUTES } from "../constants/api-routes";
import type { ApiResponse } from "../../../schema";
import { documentFilesFormData } from "../../document-templates/api";
import type { DocumentTemplateFiles } from "../../document-templates/schemas";
import type {
  DocumentCreateRequest,
  DocumentDetail,
  DocumentEditor,
  DocumentEditorMode,
  DocumentListApiResponse,
  DocumentQueryRequest,
  DocumentUpdateRequest,
  LegalEntityListItem,
} from "../schemas";
import { documentEditorSchema } from "../schemas";

/**
 * One page of the organization's documents, last changed first. Needs Drive
 * access; a relation filter of another organization answers `APP_SEC_002`.
 */
export async function listDocuments(params: DocumentQueryRequest) {
  const res = await api.get<DocumentListApiResponse>(DOCUMENT_ROUTES.documents.list, { params });
  return res.data;
}

/** One document with its snapshots; the file URLs are signed and short-lived. */
export async function getDocument(documentId: string) {
  const res = await api.get<ApiResponse<DocumentDetail>>(
    DOCUMENT_ROUTES.documents.detail(documentId)
  );
  return res.data;
}

/**
 * Creates a document of a relation. A template bound to another legal entity
 * answers `DOC_VAL_002`; a legal entity of another organization `LGE_NOT_001`.
 */
export async function createDocument(data: DocumentCreateRequest) {
  const res = await api.post<ApiResponse<DocumentDetail>>(DOCUMENT_ROUTES.documents.list, data);
  return res.data;
}

/** Replaces the title, type, language and legal entity; the files stay. */
export async function updateDocument(documentId: string, data: DocumentUpdateRequest) {
  const res = await api.put<ApiResponse<DocumentDetail>>(
    DOCUMENT_ROUTES.documents.detail(documentId),
    data
  );
  return res.data;
}

/**
 * Replaces both files of a document in one multipart request with the parts
 * `html` and `pdf`. Snapshots already attached to mails keep their copy. A
 * part that is not HTML or PDF answers `DOC_VAL_001`.
 */
export async function replaceDocumentFiles(documentId: string, files: DocumentTemplateFiles) {
  const res = await api.put<ApiResponse<DocumentDetail>>(
    DOCUMENT_ROUTES.documents.files(documentId),
    documentFilesFormData(files),
    { headers: { "Content-Type": "multipart/form-data" } }
  );
  return res.data;
}

/**
 * How long one library file may take to upload. The client's default of
 * seconds would cut off a large file on an ordinary connection.
 */
const LIBRARY_UPLOAD_TIMEOUT_MS = 30 * 60 * 1000;

/**
 * Stores one file of any type as a FILE document in a folder, or at the root
 * for null. The title is the file name. `onProgress` gets the share of bytes
 * sent, from 0 to 1. A file over 250 MiB answers 413 `GEN_API_008`; a folder
 * that is gone `DOC_NOT_003`.
 */
export async function uploadDocumentFile(
  file: File,
  folderId: string | null,
  onProgress: (fraction: number) => void
) {
  const formData = new FormData();
  formData.append("file", file, file.name);
  if (folderId !== null) formData.append("folderId", folderId);
  const res = await api.post<ApiResponse<DocumentDetail>>(
    DOCUMENT_ROUTES.documents.upload,
    formData,
    {
      headers: { "Content-Type": "multipart/form-data" },
      timeout: LIBRARY_UPLOAD_TIMEOUT_MS,
      onUploadProgress: (event) => {
        if (event.total) onProgress(event.loaded / event.total);
      },
    }
  );
  return res.data;
}

/** Removes the document and its files; the snapshots on mails stay. */
export async function deleteDocument(documentId: string): Promise<void> {
  await api.delete(DOCUMENT_ROUTES.documents.detail(documentId));
}

/**
 * The signed config that opens a document in the office editor. EDIT needs
 * write access to the library, VIEW read access. A file the editor cannot
 * open (HTML, not docx or xlsx, over 100 MiB, nothing stored) answers 422
 * `DOC_VAL_008`; an editor the server has no address or secret for, 409
 * `DOC_STA_005`; a document of another organization, 404 `DOC_NOT_002`. The
 * answer is parsed, as its URL becomes the source of a script.
 */
export async function getDocumentEditor(documentId: string, mode: DocumentEditorMode) {
  const res = await api.get<ApiResponse<DocumentEditor>>(
    DOCUMENT_ROUTES.documents.editor(documentId),
    {
      params: { mode },
    }
  );
  return { ...res.data, data: documentEditorSchema.parse(res.data.data) };
}

/** Every legal entity of the organization, by short name; unpaged. */
export async function listLegalEntities() {
  const res = await api.get<ApiResponse<LegalEntityListItem[]>>(DOCUMENT_ROUTES.legalEntities.list);
  return res.data;
}
