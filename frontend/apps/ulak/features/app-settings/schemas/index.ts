import { z } from "zod";

/**
 * The key prefixes of an organization, read by any member and set by an
 * ADMIN or OWNER through `/organizations/{organizationId}/key-sequences`. Each
 * kind of numbered record (`KCTL-01`, `KVE-01`) takes its key from the prefix
 * of its kind.
 */

// ── Field rules ─────────────────────────────────────────────────────

/**
 * The backend's rule for every key prefix: 2 to 10 upper-case letters and
 * digits, starting with a letter. The form checks it as typed, so an invalid
 * prefix never reaches the API.
 */
export const KEY_PREFIX_PATTERN = /^[A-Z][A-Z0-9]{1,9}$/;

// ── Enum Schemas ────────────────────────────────────────────────────

/** The kinds of numbered records, in the order the API lists them. */
export const KeySequenceKindSchema = z.enum([
  "CONTROL",
  "ASSET",
  "RISK",
  "EVIDENCE",
  "POLICY",
  "VULNERABILITY",
  "PLAYBOOK",
]);
export type KeySequenceKind = z.infer<typeof KeySequenceKindSchema>;
export const KeySequenceKind = KeySequenceKindSchema.enum;

// ── Response Schemas ────────────────────────────────────────────────

/** One kind's prefix in force: the saved one, or the default when none was saved. */
export const keySequencePrefixSchema = z.object({
  kind: KeySequenceKindSchema,
  prefix: z.string(),
});

// ── Request Schemas ─────────────────────────────────────────────────

/**
 * Body of PUT /organizations/{organizationId}/key-sequences. Kinds left out
 * keep their prefix; the API refuses an empty list and a kind given twice.
 */
export const keySequencePrefixesUpdateRequestSchema = z.object({
  prefixes: z.array(keySequencePrefixSchema).min(1),
});

// ── Form Schema ─────────────────────────────────────────────────────

/**
 * One prefix as typed: surrounding spaces dropped and upper-cased before the
 * rule is checked, so a lower-case prefix is valid and saved in capitals.
 * `invalidMessage` names the kind, so each card says which prefix is wrong.
 */
export const createKeyPrefixFormSchema = (invalidMessage: string) =>
  z.object({
    prefix: z.string().trim().toUpperCase().regex(KEY_PREFIX_PATTERN, invalidMessage),
  });

// ── Inferred Types ──────────────────────────────────────────────────

export type KeySequencePrefix = z.infer<typeof keySequencePrefixSchema>;
export type KeySequencePrefixesUpdateRequest = z.infer<
  typeof keySequencePrefixesUpdateRequestSchema
>;
export type KeyPrefixFormValues = z.infer<ReturnType<typeof createKeyPrefixFormSchema>>;
