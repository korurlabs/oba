import {
  DOCUMENT_TEMPLATE_LIMITS,
  type DocumentTemplateQueryRequest,
} from "../../document-templates/schemas";
import { PICKER_SIZE } from "../schemas";

/**
 * The template query of a select's search. With a legal entity it lists that
 * legal entity's own templates and those every legal entity may use.
 */
export function templatePickerQuery(
  search: string,
  legalEntityId: string | null
): DocumentTemplateQueryRequest {
  const query: DocumentTemplateQueryRequest = { page: 1, amount: PICKER_SIZE };
  const trimmed = search.trim().slice(0, DOCUMENT_TEMPLATE_LIMITS.searchMax);
  if (trimmed) query.search = trimmed;
  if (legalEntityId) query.legalEntityId = legalEntityId;
  return query;
}
