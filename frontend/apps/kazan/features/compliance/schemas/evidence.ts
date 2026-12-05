import { z } from "zod";
import { dateOnlySchema, instantSchema } from "@oba/shared/lib/date-schemas";

// ── Limits (mirror the evidence request on the server) ───────────────

export const EVIDENCE_TITLE_MAX_LENGTH = 255;
export const EVIDENCE_DESCRIPTION_MAX_LENGTH = 5000;
export const EVIDENCE_CONTROLS_MAX = 100;

// ── Enum Schemas ────────────────────────────────────────────────────

/**
 * Where the proof comes from. Exactly one source matches the type: a Kazan
 * pull request, a ticket, a backup run, or one or more attached files.
 */
export const EvidenceTypeSchema = z.enum(["PULL_REQUEST", "TICKET", "BACKUP_RUN", "FILE"]);
export type EvidenceType = z.infer<typeof EvidenceTypeSchema>;
export const EvidenceType = EvidenceTypeSchema.enum;
export const EVIDENCE_TYPES: readonly EvidenceType[] = EvidenceTypeSchema.options;

/** Server sort keys of the evidence list; `key` sorts by the number behind it. */
export const EvidenceSortBySchema = z.enum(["key", "title", "type", "collectedAt", "validUntil"]);
export type EvidenceSortBy = z.infer<typeof EvidenceSortBySchema>;
export const EVIDENCE_SORT_BY: readonly EvidenceSortBy[] = EvidenceSortBySchema.options;

// ── Request Schemas ─────────────────────────────────────────────────

/** Query of the evidence list, which is not paged. `key` is an exact match. */
export const evidenceListParamsSchema = z.object({
  search: z.string().optional(),
  key: z.string().optional(),
  type: EvidenceTypeSchema.optional(),
  controlId: z.string().optional(),
  sortBy: EvidenceSortBySchema,
  sortDirection: z.enum(["asc", "desc"]),
});

/**
 * Body of create and of the full edit, with the linked controls. Only the
 * source column of the type is set; the others are null.
 */
export const evidenceRequestSchema = z.object({
  title: z.string().min(1).max(EVIDENCE_TITLE_MAX_LENGTH),
  description: z.string().max(EVIDENCE_DESCRIPTION_MAX_LENGTH).nullable(),
  type: EvidenceTypeSchema,
  pullRequestId: z.string().nullable(),
  ticketId: z.string().nullable(),
  backupRunId: z.string().nullable(),
  collectedAt: dateOnlySchema,
  validUntil: dateOnlySchema.nullable(),
  controlIds: z.array(z.string()).max(EVIDENCE_CONTROLS_MAX),
});

// ── Form Schema ─────────────────────────────────────────────────────

/** A UUID anywhere in a pasted value, such as a Kazan pull request link. */
const UUID_PATTERN = /[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/i;

/** The Kazan pull request id in a pasted link or id, or null when there is none. */
export function pullRequestIdFromInput(input: string): string | null {
  const match = UUID_PATTERN.exec(input.trim());
  return match ? match[0].toLowerCase() : null;
}

interface EvidenceFormOptions {
  /**
   * True when files are staged before the evidence exists (create): a file
   * evidence then needs at least one. On edit the files are uploaded at once.
   */
  requireStagedFiles: boolean;
}

/**
 * The evidence form with translated messages; `t` is the `compliance`
 * translator. The source field of the chosen type is required; valid until,
 * when set, may not lie before the collection date.
 */
export const createEvidenceFormSchema = (
  t: (key: string) => string,
  { requireStagedFiles }: EvidenceFormOptions
) =>
  z
    .object({
      title: z
        .string()
        .trim()
        .min(1, t("evidence.errors.titleRequired"))
        .max(EVIDENCE_TITLE_MAX_LENGTH, t("evidence.errors.tooLong")),
      description: z
        .string()
        .trim()
        .max(EVIDENCE_DESCRIPTION_MAX_LENGTH, t("evidence.errors.tooLong")),
      type: EvidenceTypeSchema,
      pullRequest: z.string().trim(),
      ticketId: z.string(),
      backupRunId: z.string(),
      stagedFileCount: z.number().int().min(0),
      collectedAt: dateOnlySchema.or(z.literal("")),
      validUntil: dateOnlySchema.or(z.literal("")),
      controlIds: z
        .array(z.string())
        .max(EVIDENCE_CONTROLS_MAX, t("evidence.errors.tooManyControls")),
    })
    .superRefine((values, ctx) => {
      if (values.collectedAt === "") {
        ctx.addIssue({
          code: "custom",
          path: ["collectedAt"],
          message: t("evidence.errors.collectedAtRequired"),
        });
      }
      if (values.validUntil !== "" && values.collectedAt !== "") {
        if (values.validUntil < values.collectedAt) {
          ctx.addIssue({
            code: "custom",
            path: ["validUntil"],
            message: t("evidence.errors.validUntilBeforeCollected"),
          });
        }
      }
      switch (values.type) {
        case EvidenceType.PULL_REQUEST:
          if (!pullRequestIdFromInput(values.pullRequest)) {
            ctx.addIssue({
              code: "custom",
              path: ["pullRequest"],
              message: t("evidence.errors.pullRequestRequired"),
            });
          }
          break;
        case EvidenceType.TICKET:
          if (values.ticketId === "") {
            ctx.addIssue({
              code: "custom",
              path: ["ticketId"],
              message: t("evidence.errors.ticketRequired"),
            });
          }
          break;
        case EvidenceType.BACKUP_RUN:
          if (values.backupRunId === "") {
            ctx.addIssue({
              code: "custom",
              path: ["backupRunId"],
              message: t("evidence.errors.backupRunRequired"),
            });
          }
          break;
        case EvidenceType.FILE:
          if (requireStagedFiles && values.stagedFileCount === 0) {
            ctx.addIssue({
              code: "custom",
              path: ["stagedFileCount"],
              message: t("evidence.errors.fileRequired"),
            });
          }
          break;
      }
    });

// ── Response Schemas ────────────────────────────────────────────────

export const evidencePullRequestSchema = z.object({
  id: z.string(),
  title: z.string(),
  url: z.string().nullable(),
});

export const evidenceTicketSchema = z.object({
  id: z.string(),
  key: z.string(),
  title: z.string(),
});

export const evidenceControlSchema = z.object({
  id: z.string(),
  key: z.string(),
  name: z.string(),
});

/** An evidence item as the server returns it; only the source of its type is set. */
export const evidenceSchema = z.object({
  id: z.string(),
  key: z.string(),
  number: z.number().int(),
  title: z.string(),
  description: z.string().nullable(),
  type: EvidenceTypeSchema,
  pullRequest: evidencePullRequestSchema.nullable(),
  ticket: evidenceTicketSchema.nullable(),
  backupRunId: z.string().nullable(),
  collectedAt: dateOnlySchema,
  collectedById: z.string().nullable(),
  collectedByFirstName: z.string().nullable(),
  collectedByLastName: z.string().nullable(),
  validUntil: dateOnlySchema.nullable(),
  controls: z.array(evidenceControlSchema),
  updatedAt: instantSchema,
});

// ── Inferred Types ──────────────────────────────────────────────────

export type EvidenceListParams = z.infer<typeof evidenceListParamsSchema>;
export type EvidenceRequest = z.infer<typeof evidenceRequestSchema>;
export type EvidenceFormInput = z.input<ReturnType<typeof createEvidenceFormSchema>>;
export type EvidenceFormValues = z.output<ReturnType<typeof createEvidenceFormSchema>>;
export type EvidencePullRequest = z.infer<typeof evidencePullRequestSchema>;
export type EvidenceTicket = z.infer<typeof evidenceTicketSchema>;
export type EvidenceControl = z.infer<typeof evidenceControlSchema>;
export type Evidence = z.infer<typeof evidenceSchema>;
