import type { useTranslations } from "next-intl";
import { z } from "zod";
import { instantSchema } from "@oba/shared/lib/date-schemas";

/** ACTIVE starts runs, PAUSED was halted by Skills, STOPPED was never started or a person stopped it. */
export const DutyStatusSchema = z.enum(["ACTIVE", "PAUSED", "STOPPED"]);
export type DutyStatus = z.infer<typeof DutyStatusSchema>;
export const DutyStatus = DutyStatusSchema.enum;

/** `GET /duties`: 1-based page, newest first; the server refuses more than 50 rows. */
export const dutyQueryRequestSchema = z.object({
  page: z.number().int().min(1).optional(),
  amount: z.number().int().min(1).max(50).optional(),
});

/** `GET /duties/{id}/journal`: 1-based page, newest first; the server refuses a page above 10000 and more than 50 rows. */
export const dutyJournalQueryRequestSchema = z.object({
  page: z.number().int().min(1).max(10000).optional(),
  amount: z.number().int().min(1).max(50).optional(),
});

/** The version the person read: whoever starts a duty approves its goal, so a changed duty must not start. */
export const dutyStartRequestSchema = z.object({ version: z.number().int() });

// The limits equal the server's; the server stays the authority.
export const DUTY_LIMITS = {
  nameMax: 120,
  goalMax: 4000,
  runsPerDayMin: 1,
  runsPerDayMax: 10,
  ticketStartsPerWeekMin: 0,
  ticketStartsPerWeekMax: 20,
} as const;

/** At least one character that is not a space of any kind: a text of only no-break spaces reads as empty. */
const CONTENT_PATTERN = /[^\s\p{Z}]/u;

/**
 * A character that a reader cannot see. The goal reaches an agent as written, so with
 * one of these it could say more than the person read. The set equals the server's:
 * tab and line breaks pass, and an emoji with a variation selector is refused too.
 */
const HIDDEN_CHARACTER_PATTERN =
  /(?![\t\n\r])[\p{Cc}\p{Cf}\p{Co}\p{Cs}\p{Zl}\p{Zp}\u034F\u115F\u1160\u17B4\u17B5\u180B-\u180F\u2065\u2800\u3164\uFE00-\uFE0F\uFFA0\uFFF0-\uFFF8\u{16FE4}\u{1D159}\u{E0000}-\u{E0FFF}]/u;

/** The translator of the `duties` messages, which word the refusals of the duty form. */
export type DutiesTranslator = ReturnType<typeof useTranslations<"duties">>;

/**
 * A duty as a person types it, turned into the body of `POST /duties`. Texts are
 * measured and sent as typed, because the server counts the spaces around them too
 * and strips them only when it stores the text.
 */
export const createDutyRequestSchema = (t: DutiesTranslator) => {
  const visibleText = (max: number, required: string, tooLong: string) =>
    z
      .string()
      .regex(CONTENT_PATTERN, required)
      .max(max, tooLong)
      .refine((text) => !HIDDEN_CHARACTER_PATTERN.test(text), t("form.validation.hiddenCharacter"));

  // The digits are checked before the conversion, which would read an empty field as 0.
  const wholeNumber = (min: number, max: number) => {
    const message = t("form.validation.wholeNumber", { min, max });
    return z
      .string()
      .regex(/^[0-9]+$/, message)
      .transform(Number)
      .refine((value) => value >= min && value <= max, message);
  };

  return z.object({
    name: visibleText(
      DUTY_LIMITS.nameMax,
      t("form.validation.nameRequired"),
      t("form.validation.nameTooLong", { max: DUTY_LIMITS.nameMax })
    ),
    goal: visibleText(
      DUTY_LIMITS.goalMax,
      t("form.validation.goalRequired"),
      t("form.validation.goalTooLong", { max: DUTY_LIMITS.goalMax })
    ),
    workflowName: z.string().regex(/^[a-z0-9][a-z0-9-]{0,63}$/, t("form.validation.workflowName")),
    maxRunsPerDay: wholeNumber(DUTY_LIMITS.runsPerDayMin, DUTY_LIMITS.runsPerDayMax),
    maxTicketStartsPerWeek: wholeNumber(
      DUTY_LIMITS.ticketStartsPerWeekMin,
      DUTY_LIMITS.ticketStartsPerWeekMax
    ),
    agentUserId: z.string().min(1, t("form.validation.agentRequired")),
    namedUserId: z.string().min(1, t("form.validation.namedUserRequired")),
    repositoryId: z.string().min(1, t("form.validation.repositoryRequired")),
    /** Time of day in UTC as `HH:mm`, not an instant. */
    startTime: z.string().regex(/^([01][0-9]|2[0-3]):[0-5][0-9]$/, t("form.validation.startTime")),
  });
};

/** A user or repository; `name` is null when the organization has no such user or repository. */
export const dutyReferenceResponseSchema = z.object({
  id: z.string(),
  name: z.string().nullable(),
});

export const dutyListResponseSchema = z.object({
  id: z.string(),
  name: z.string(),
  status: DutyStatusSchema,
  agent: dutyReferenceResponseSchema,
  /** The person who is told when the duty needs attention. */
  namedUser: dutyReferenceResponseSchema,
  repository: dutyReferenceResponseSchema,
  workflowName: z.string(),
  maxRunsPerDay: z.number().int(),
  maxTicketStartsPerWeek: z.number().int(),
  /** Time of day in UTC as `HH:mm`, not an instant. */
  startTime: z.string(),
});

export const dutyDetailResponseSchema = dutyListResponseSchema.extend({
  /** Written by a person, so untrusted plain text. */
  goal: z.string(),
  version: z.number().int(),
});

/**
 * What one run of a duty saw, did and why. The three texts are written by an agent and may
 * repeat what a stranger wrote, so they are untrusted plain text: never HTML, Markdown or links.
 * They have no maximum length, because the server replaces each hidden character with a longer
 * visible marker, so a served text can be longer than the stored one.
 */
export const dutyJournalEntryListResponseSchema = z.object({
  id: z.string(),
  runId: z.string(),
  createdAt: instantSchema,
  observation: z.string(),
  action: z.string(),
  reason: z.string(),
});

export type DutyQueryRequest = z.infer<typeof dutyQueryRequestSchema>;
export type DutyJournalQueryRequest = z.infer<typeof dutyJournalQueryRequestSchema>;
export type DutyStartRequest = z.infer<typeof dutyStartRequestSchema>;
export type DutyCreateRequest = z.output<ReturnType<typeof createDutyRequestSchema>>;
/** Replaces every field; the version is the one the person changed, so a newer duty is never overwritten unseen. */
export type DutyUpdateRequest = DutyCreateRequest & Pick<DutyDetailResponse, "version">;
export type DutyListResponse = z.infer<typeof dutyListResponseSchema>;
export type DutyDetailResponse = z.infer<typeof dutyDetailResponseSchema>;
export type DutyJournalEntryListResponse = z.infer<typeof dutyJournalEntryListResponseSchema>;
