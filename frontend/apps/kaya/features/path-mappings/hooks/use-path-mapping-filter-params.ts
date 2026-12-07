"use client";

import {
  parseAsArrayOf,
  parseAsBoolean,
  parseAsString,
  parseAsStringEnum,
  useQueryStates,
} from "nuqs";
import type { Values } from "nuqs";

import { AgentProviderSchema, SourceKindSchema, ProviderDeliveryMethodSchema } from "../schemas";

/**
 * The page's search and filters, kept in the URL so a reload or a shared link
 * shows the same rows. Choosing no provider shows Claude Code and Codex; no kind and no
 * delivery keep every row; `diff` keeps only the rows where the shown providers differ.
 */
export const pathMappingFilterParams = {
  providers: parseAsArrayOf(parseAsStringEnum(AgentProviderSchema.options)).withDefault([]),
  kinds: parseAsArrayOf(parseAsStringEnum(SourceKindSchema.options)).withDefault([]),
  delivery: parseAsArrayOf(parseAsStringEnum(ProviderDeliveryMethodSchema.options)).withDefault([]),
  diff: parseAsBoolean.withDefault(false),
  search: parseAsString.withDefault(""),
};

export type PathMappingFilterParams = Values<typeof pathMappingFilterParams>;

export function usePathMappingFilterParams() {
  return useQueryStates(pathMappingFilterParams);
}
