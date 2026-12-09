import { z } from "zod";
import { instantSchema } from "@oba/shared/lib/date-schemas";

// ── Limits (mirror the playbook request on the server) ─────────────

export const PLAYBOOK_TITLE_MAX_LENGTH = 255;
export const PLAYBOOK_DESCRIPTION_MAX_LENGTH = 20000;
export const PLAYBOOK_RUNBOOKS_MIN = 1;
export const PLAYBOOK_RUNBOOKS_MAX = 20;
export const PLAYBOOK_CONDITION_MAX_LENGTH = 2000;
export const PLAYBOOK_SEARCH_MAX_LENGTH = 255;
/** The longest key filter the server takes. */
export const PLAYBOOK_KEY_MAX_LENGTH = 32;

// ── Error Codes ─────────────────────────────────────────────────────

/** Refusals of a playbook call that the client names in its own words. */
export const PLAYBOOK_ERROR_CODES = {
  /** The playbook is gone, or belongs to another organization (404). */
  notFound: "KAZ_NOT_033",
  /** Someone else saved the playbook after it was read (409). */
  versionOutdated: "KAZ_STA_041",
  /** Open incident or drill tickets, or alert routes, still use the playbook (409). */
  inUse: "KAZ_STA_042",
  /** A listed runbook was deleted or belongs to another organization (422). */
  runbookNotFound: "KAZ_VAL_095",
  /** The member's role is too low: a guest for any call, a member for a write (403). */
  notAllowed: "ORG_SEC_003",
  /** A field broke a limit the form did not catch, or a runbook is listed twice (422). */
  invalid: "GEN_VAL_001",
} as const;

// ── Enum Schemas ────────────────────────────────────────────────────

/** The `sortBy` values the server accepts; `key` sorts by number, so KPBK-100 follows KPBK-99. */
export const PlaybookSortBySchema = z.enum(["key", "title", "updatedAt"]);
export type PlaybookSortBy = z.infer<typeof PlaybookSortBySchema>;
export const PlaybookSortBy = PlaybookSortBySchema.enum;

export const PLAYBOOK_SORT_BYS: readonly PlaybookSortBy[] = PlaybookSortBySchema.options;

// ── Request Schemas ─────────────────────────────────────────────────

/** One entry: the runbook to consider and when to run it. */
export const playbookRunbookRequestSchema = z.object({
  runbookId: z.string().min(1),
  condition: z.string().trim().min(1).max(PLAYBOOK_CONDITION_MAX_LENGTH),
});

/** Body of create: the entries in the order the agent considers them. */
export const playbookCreateRequestSchema = z.object({
  title: z.string().trim().min(1).max(PLAYBOOK_TITLE_MAX_LENGTH),
  description: z.string().max(PLAYBOOK_DESCRIPTION_MAX_LENGTH).nullable(),
  runbooks: z
    .array(playbookRunbookRequestSchema)
    .min(PLAYBOOK_RUNBOOKS_MIN)
    .max(PLAYBOOK_RUNBOOKS_MAX),
});

/** Body of the full edit: create plus the version that was read. A null description clears it. */
export const playbookUpdateRequestSchema = playbookCreateRequestSchema.extend({
  version: z.number().int(),
});

/** Query of the list, which the server sends whole (no pages). */
export const playbookListParamsSchema = z.object({
  sortBy: PlaybookSortBySchema,
  sortDirection: z.enum(["asc", "desc"]),
  search: z.string().max(PLAYBOOK_SEARCH_MAX_LENGTH).optional(),
  /** Exact key, case ignored: at most one playbook, where `search` is partial. */
  key: z.string().max(PLAYBOOK_KEY_MAX_LENGTH).optional(),
});

// ── Form Schema ─────────────────────────────────────────────────────

/**
 * Builds the create and edit form schema with translated messages. `t` is the
 * `playbooks` translator. A runbook may appear once per playbook, as the
 * server requires (422 `GEN_VAL_001` on `runbooks`), so a repeat is marked on
 * the row that repeats it.
 */
export const createPlaybookFormSchema = (t: (key: string) => string) =>
  z.object({
    title: z
      .string()
      .trim()
      .min(1, t("errors.titleRequired"))
      .max(PLAYBOOK_TITLE_MAX_LENGTH, t("errors.titleTooLong")),
    description: z
      .string()
      .trim()
      .max(PLAYBOOK_DESCRIPTION_MAX_LENGTH, t("errors.descriptionTooLong")),
    runbooks: z
      .array(
        z.object({
          runbookId: z.string().min(1, t("errors.runbookRequired")),
          condition: z
            .string()
            .trim()
            .min(1, t("errors.conditionRequired"))
            .max(PLAYBOOK_CONDITION_MAX_LENGTH, t("errors.conditionTooLong")),
        })
      )
      .min(PLAYBOOK_RUNBOOKS_MIN, t("errors.runbooksRequired"))
      .max(PLAYBOOK_RUNBOOKS_MAX, t("errors.runbooksTooMany"))
      .superRefine((entries, ctx) => {
        const seen = new Set<string>();
        entries.forEach((entry, index) => {
          if (!entry.runbookId) return;
          if (seen.has(entry.runbookId)) {
            ctx.addIssue({
              code: "custom",
              path: [index, "runbookId"],
              message: t("errors.runbookDuplicate"),
            });
          }
          seen.add(entry.runbookId);
        });
      }),
  });

// ── Response Schemas ────────────────────────────────────────────────

/**
 * A stored entry with the runbook's key and title. An entry whose runbook
 * was deleted is left out by the server.
 */
export const playbookRunbookResponseSchema = z.object({
  id: z.string(),
  runbookId: z.string(),
  runbookKey: z.string(),
  runbookTitle: z.string(),
  condition: z.string(),
});

/** A row of the list: the entries are only counted. */
export const playbookListItemSchema = z.object({
  id: z.string(),
  key: z.string(),
  number: z.number(),
  title: z.string(),
  runbookCount: z.number(),
  updatedAt: instantSchema,
});

export const playbookSchema = z.object({
  id: z.string(),
  key: z.string(),
  number: z.number(),
  title: z.string(),
  description: z.string().nullable(),
  runbooks: z.array(playbookRunbookResponseSchema),
  updatedById: z.string().nullable(),
  updatedByFirstName: z.string().nullable(),
  updatedByLastName: z.string().nullable(),
  createdAt: instantSchema,
  updatedAt: instantSchema,
  version: z.number(),
});

// ── Inferred Types ──────────────────────────────────────────────────

export type PlaybookRunbook = z.infer<typeof playbookRunbookResponseSchema>;
export type PlaybookCreateRequest = z.infer<typeof playbookCreateRequestSchema>;
export type PlaybookUpdateRequest = z.infer<typeof playbookUpdateRequestSchema>;
export type PlaybookListParams = z.infer<typeof playbookListParamsSchema>;
/** What the form fields hold. */
export type PlaybookFormInput = z.input<ReturnType<typeof createPlaybookFormSchema>>;
/** What the form submits after validation. */
export type PlaybookFormValues = z.output<ReturnType<typeof createPlaybookFormSchema>>;
export type PlaybookListItem = z.infer<typeof playbookListItemSchema>;
export type Playbook = z.infer<typeof playbookSchema>;
