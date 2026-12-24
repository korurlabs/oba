/**
 * Backend route constants for document templates. Drive manages the templates
 * and Otak reads them for new documents and mail signatures, so both apps
 * call these endpoints through the shared template feature.
 */
export const DOCUMENT_TEMPLATE_ROUTES = {
  list: "/document-templates",
  detail: (templateId: string) => `/document-templates/${templateId}`,
  files: (templateId: string) => `/document-templates/${templateId}/files`,
} as const;
