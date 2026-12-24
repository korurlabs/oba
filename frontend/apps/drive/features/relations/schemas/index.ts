import { z } from "zod";
import type { ApiResponse } from "@oba/shared/schema";

/*
 * The part of an Otak relation that Drive reads: a document belongs to a
 * relation, and Drive only picks one and shows its name. Relations are managed
 * in Otak.
 */

export const RelationTypeSchema = z.enum(["LEAD", "SUPPLIER", "CUSTOMER"]);
export type RelationType = z.infer<typeof RelationTypeSchema>;
export const RelationType = RelationTypeSchema.enum;

/** The limits the server validates on a relation search. */
export const RELATION_LIMITS = {
  searchMax: 200,
} as const;

/** One page of relations, searched by name. */
export const relationQueryRequestSchema = z.object({
  search: z.string().optional(),
  page: z.number().int().min(1),
  amount: z.number().int().min(1).max(50),
});

export const relationSummarySchema = z.object({
  id: z.string(),
  name: z.string(),
  type: RelationTypeSchema,
});

export type RelationQueryRequest = z.infer<typeof relationQueryRequestSchema>;
export type RelationSummary = z.infer<typeof relationSummarySchema>;

/** The list envelope of a relation search. */
export type RelationListApiResponse = ApiResponse<RelationSummary[]>;
