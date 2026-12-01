import {
  DocumentType,
  type DocumentLanguage,
  type DocumentTemplateListItem,
  type DocumentTemplateQueryRequest,
} from "@/features/document-templates/schemas";

/** The most signatures the select lists; the server caps a page at 50. */
export const SIGNATURE_CHOICES = 50;

/** The template query of the signature select: the organization's signatures in the mail's language. */
export function signatureTemplateQuery(language: DocumentLanguage): DocumentTemplateQueryRequest {
  return { type: DocumentType.SIGNATURE, language, page: 1, amount: SIGNATURE_CHOICES };
}

/**
 * The signatures a mail in this language can carry: SIGNATURE templates with
 * their HTML stored, in that language. The list keeps the rows of the previous
 * language while the new ones load, so the language is checked here again;
 * the server refuses any other template.
 */
export function signatureChoices(
  templates: readonly DocumentTemplateListItem[],
  language: DocumentLanguage
): DocumentTemplateListItem[] {
  return templates.filter(
    (template) =>
      template.type === DocumentType.SIGNATURE && template.ready && template.language === language
  );
}
