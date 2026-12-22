import { PICKER_SIZE } from "@oba/shared/features/documents/schemas";
import { RELATION_LIMITS, type RelationQueryRequest } from "../schemas";

/** The relation query of a select's search: the first rows of every type. */
export function relationPickerQuery(search: string): RelationQueryRequest {
  const trimmed = search.trim().slice(0, RELATION_LIMITS.searchMax);
  return { ...(trimmed ? { search: trimmed } : {}), page: 1, amount: PICKER_SIZE };
}
