import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@oba/shared/schema";
import {
  HTML_MEDIA_TYPE,
  PDF_MEDIA_TYPE,
  type DocumentTemplateDetail,
  type DocumentTemplateFiles,
  type DocumentTemplateListApiResponse,
  type DocumentTemplateQueryRequest,
  type DocumentTemplateRequest,
  type DocumentTemplateUpload,
} from "../schemas";

/** One page of the organization's templates, ordered by name, then language. */
export async function listDocumentTemplates(params: DocumentTemplateQueryRequest) {
  const res = await api.get<DocumentTemplateListApiResponse>(API_ROUTES.documentTemplates.list, {
    params,
  });
  return res.data;
}

/** One template with its content; the file URLs are signed and short-lived. */
export async function getDocumentTemplate(templateId: string) {
  const res = await api.get<ApiResponse<DocumentTemplateDetail>>(
    API_ROUTES.documentTemplates.detail(templateId)
  );
  return res.data;
}

/**
 * Creates a template without files. A name the organization already has in
 * this language, case ignored, is refused with `DOC_STA_001`. ADMIN or
 * OWNER only.
 */
export async function createDocumentTemplate(data: DocumentTemplateRequest) {
  const res = await api.post<ApiResponse<DocumentTemplateDetail>>(
    API_ROUTES.documentTemplates.list,
    data
  );
  return res.data;
}

/** Replaces every field, the type included; the files are kept. ADMIN or OWNER only. */
export async function updateDocumentTemplate(templateId: string, data: DocumentTemplateRequest) {
  const res = await api.put<ApiResponse<DocumentTemplateDetail>>(
    API_ROUTES.documentTemplates.detail(templateId),
    data
  );
  return res.data;
}

/**
 * The multipart body of a files upload: the parts `html` and `pdf`, each sent with its media type set, because the
 * server checks the declared type and a browser may give a picked file none. Without a PDF the `pdf` part is left
 * out, which the server takes only for a SIGNATURE template.
 */
export function documentFilesFormData(
  files: DocumentTemplateFiles | DocumentTemplateUpload
): FormData {
  const formData = new FormData();
  formData.append("html", new Blob([files.html], { type: HTML_MEDIA_TYPE }), files.html.name);
  if (files.pdf) {
    formData.append("pdf", new Blob([files.pdf], { type: PDF_MEDIA_TYPE }), files.pdf.name);
  }
  return formData;
}

/**
 * Replaces the files of a template in one multipart request with the parts
 * `html` and `pdf`. A part that is not HTML or PDF, or a missing PDF for a
 * type other than SIGNATURE, answers `DOC_VAL_001`; a SIGNATURE HTML without
 * its signature table or with content a mail may not carry answers
 * `DOC_VAL_005` with the reason under `html`. ADMIN or OWNER only.
 */
export async function replaceDocumentTemplateFiles(
  templateId: string,
  files: DocumentTemplateUpload
) {
  const res = await api.put<ApiResponse<DocumentTemplateDetail>>(
    API_ROUTES.documentTemplates.files(templateId),
    documentFilesFormData(files),
    { headers: { "Content-Type": "multipart/form-data" } }
  );
  return res.data;
}

/** Removes the template and its files; attachments copied from it stay. ADMIN or OWNER only. */
export async function deleteDocumentTemplate(templateId: string): Promise<void> {
  await api.delete(API_ROUTES.documentTemplates.detail(templateId));
}
