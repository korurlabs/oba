"use client";

import {
  parseAsArrayOf,
  parseAsBoolean,
  parseAsString,
  parseAsStringEnum,
  useQueryStates,
} from "nuqs";
import type { Values } from "nuqs";

import { AgentToolSchema, SourceKindSchema, ToolDeliverySchema } from "../schemas";

/**
 * The page's search and filters, kept in the URL so a reload or a shared link
 * shows the same rows. No tool shows Claude Code and Codex; no kind and no
 * delivery keep every row; `diff` keeps only the rows where the shown tools differ.
 */
export const pathMappingFilterParams = {
  tools: parseAsArrayOf(parseAsStringEnum(AgentToolSchema.options)).withDefault([]),
  kinds: parseAsArrayOf(parseAsStringEnum(SourceKindSchema.options)).withDefault([]),
  delivery: parseAsArrayOf(parseAsStringEnum(ToolDeliverySchema.options)).withDefault([]),
  diff: parseAsBoolean.withDefault(false),
  search: parseAsString.withDefault(""),
};

export type PathMappingFilterParams = Values<typeof pathMappingFilterParams>;

export function usePathMappingFilterParams() {
  return useQueryStates(pathMappingFilterParams);
}
