import { z } from "zod";

import { releaseResponseSchema } from "@/features/releases/schemas";
import { PACK_LIMITS, repositoryPackItemRequestSchema } from "@/features/scope/schemas";

// ── Enum Schemas ───────────────────────────────────────────────────
export const RepositoryStatusSchema = z.enum(["ACTIVE", "ARCHIVED"]);
export type RepositoryStatus = z.infer<typeof RepositoryStatusSchema>;
export const RepositoryStatus = RepositoryStatusSchema.enum;

// ── Request Schemas ─────────────────────────────────────────────────
/**
 * `POST /repositories`: the client checks presence and length of the remote
 * only; the server alone decides whether it has an accepted git form.
 */
export const repositoryCreateRequestSchema = z.object({
  remoteUrl: z
    .string()
    .trim()
    .min(1, "Enter the git remote.")
    .max(500, "A remote has at most 500 characters."),
  /** Empty leaves the name to the server, which takes the last part of the remote. */
  name: z
    .string()
    .trim()
    .max(100, "A name has at most 100 characters.")
    .transform((name) => (name === "" ? undefined : name))
    .optional(),
  /**
   * The repository's own packs in display order, each at the root or in a
   * folder; left out, the first release composes the required packs only.
   */
  packs: z
    .array(repositoryPackItemRequestSchema)
    .max(
      PACK_LIMITS.repositoryPacksMax,
      `A repository uses at most ${PACK_LIMITS.repositoryPacksMax} packs.`
    )
    .optional(),
});

export const repositoryUpdateRequestSchema = z.object({
  name: z
    .string()
    .trim()
    .min(1, "Enter a name.")
    .max(100, "A name has at most 100 characters.")
    .optional(),
  /** "" removes the template. */
  ticketUrlTemplate: z
    .string()
    .trim()
    .max(500, "A template has at most 500 characters.")
    .refine(
      (value: string) => value === "" || /^https:\/\/\S*\{key\}\S*$/.test(value),
      "Use an https URL that contains {key}, such as https://tickets.example.com/browse/{key}."
    )
    .optional(),
  status: RepositoryStatusSchema.optional(),
});

// ── Response Schemas ────────────────────────────────────────────────
/** A repository of `GET /repositories`, archived ones included. */
export const repositoryListResponseSchema = z.object({
  id: z.string(),
  name: z.string(),
  remoteUrl: z.string(),
  ticketUrlTemplate: z.string().nullish(),
  status: RepositoryStatusSchema,
  createdAt: z.string(),
  updatedAt: z.string().nullish(),
});

/** The connected repository and the first release Kaya built for it; never without a release. */
export const repositoryCreateResponseSchema = z.object({
  repository: repositoryListResponseSchema,
  release: releaseResponseSchema,
});

// ── Inferred Types ──────────────────────────────────────────────────
export type RepositoryCreateRequest = z.infer<typeof repositoryCreateRequestSchema>;
export type RepositoryCreateResponse = z.infer<typeof repositoryCreateResponseSchema>;
export type RepositoryUpdateRequest = z.infer<typeof repositoryUpdateRequestSchema>;
export type RepositoryListResponse = z.infer<typeof repositoryListResponseSchema>;
