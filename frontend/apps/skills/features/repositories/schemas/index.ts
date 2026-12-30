import { z } from "zod";

import { releaseResponseSchema } from "@/features/releases/schemas";
import { PACK_LIMITS, createRepositoryPackItemRequestSchema } from "@/features/scope/schemas";

// ── Enum Schemas ───────────────────────────────────────────────────
export const RepositoryStatusSchema = z.enum(["ACTIVE", "ARCHIVED"]);
export type RepositoryStatus = z.infer<typeof RepositoryStatusSchema>;
export const RepositoryStatus = RepositoryStatusSchema.enum;

// ── Request Schemas ─────────────────────────────────────────────────
/**
 * `POST /repositories`: the client checks presence and length of the remote
 * only; the server alone decides whether it has an accepted git form. `t` is
 * the `repositories` translator, `tScope` the `scope` one of the pack rows.
 */
export const createRepositoryCreateRequestSchema = (
  t: (key: string, values?: Record<string, number>) => string,
  tScope: (key: string, values?: Record<string, number>) => string
) =>
  z.object({
    remoteUrl: z.string().trim().min(1, t("form.remoteRequired")).max(500, t("form.remoteTooLong")),
    /** Empty leaves the name to the server, which takes the last part of the remote. */
    name: z
      .string()
      .trim()
      .max(100, t("form.nameTooLong"))
      .transform((name) => (name === "" ? undefined : name))
      .optional(),
    /**
     * The repository's own packs in display order, each at the root or in a
     * folder; left out, the first release composes the required packs only.
     */
    packs: z
      .array(createRepositoryPackItemRequestSchema(tScope))
      .max(
        PACK_LIMITS.repositoryPacksMax,
        t("form.packsTooMany", { max: PACK_LIMITS.repositoryPacksMax })
      )
      .optional(),
  });

/** `PATCH /repositories/{id}`; `t` is the `repositories` translator. */
export const createRepositoryUpdateRequestSchema = (t: (key: string) => string) =>
  z.object({
    name: z
      .string()
      .trim()
      .min(1, t("form.nameRequired"))
      .max(100, t("form.nameTooLong"))
      .optional(),
    /** "" removes the template. */
    ticketUrlTemplate: z
      .string()
      .trim()
      .max(500, t("form.templateTooLong"))
      .refine(
        (value: string) => value === "" || /^https:\/\/\S*\{key\}\S*$/.test(value),
        t("form.templateInvalid")
      )
      .optional(),
    status: RepositoryStatusSchema.optional(),
  });

// ── Response Schemas ────────────────────────────────────────────────
/** A repository of `GET /repositories`, archived ones included, and of `GET /repositories/{id}`. */
export const repositoryListResponseSchema = z.object({
  id: z.string(),
  name: z.string(),
  remoteUrl: z.string(),
  ticketUrlTemplate: z.string().nullish(),
  status: RepositoryStatusSchema,
  createdAt: z.string(),
  updatedAt: z.string().nullish(),
});

/** The connected repository and the first release Skills built for it; never without a release. */
export const repositoryCreateResponseSchema = z.object({
  repository: repositoryListResponseSchema,
  release: releaseResponseSchema,
});

// ── Inferred Types ──────────────────────────────────────────────────
export type RepositoryCreateRequest = z.infer<
  ReturnType<typeof createRepositoryCreateRequestSchema>
>;
export type RepositoryCreateResponse = z.infer<typeof repositoryCreateResponseSchema>;
export type RepositoryUpdateRequest = z.infer<
  ReturnType<typeof createRepositoryUpdateRequestSchema>
>;
export type RepositoryListResponse = z.infer<typeof repositoryListResponseSchema>;
