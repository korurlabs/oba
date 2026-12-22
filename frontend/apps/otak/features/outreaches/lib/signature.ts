import type { SelectOption } from "@oba/shared/features/form";
import {
  DocumentType,
  type DocumentLanguage,
  type DocumentTemplateListItem,
  type DocumentTemplateQueryRequest,
} from "@oba/shared/features/document-templates/schemas";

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

/**
 * The options of a signature select: the usable signatures by name, and the
 * selected one as well when it is no longer usable (not ready, or its
 * template moved to another language), so a stored signature stays visible
 * instead of an empty select that still sends it. It keeps its name when the
 * list still holds it, otherwise `unavailableLabel`.
 */
export function signatureOptions(
  templates: readonly DocumentTemplateListItem[],
  language: DocumentLanguage,
  selectedId: string,
  unavailableLabel: string
): SelectOption[] {
  const options = signatureChoices(templates, language).map((template) => ({
    value: template.id,
    label: template.name,
  }));
  if (selectedId === "" || options.some((option) => option.value === selectedId)) {
    return options;
  }
  const stored = templates.find((template) => template.id === selectedId);
  return [...options, { value: selectedId, label: stored?.name ?? unavailableLabel }];
}
