import { z } from "zod";

/**
 * Kazan's settings of an organization, read and set with the organization in
 * `X-Organization-ID`: the vulnerability key prefix through
 * `/kazan/vulnerability-settings`, the control key prefix through
 * `/kazan/compliance/settings`, which also holds the policy key prefix. Reading needs the Kazan app; setting also needs
 * ADMIN.
 */

// ── Field rules ─────────────────────────────────────────────────────

/**
 * The backend's rule for a vulnerability key prefix: 2 to 10 upper-case
 * letters and digits, starting with a letter. The form checks it as typed, so
 * an invalid prefix never reaches the API.
 */
export const VULNERABILITY_KEY_PREFIX_PATTERN = /^[A-Z][A-Z0-9]{1,9}$/;

/** The prefix in force for an organization that never set one. */
export const DEFAULT_VULNERABILITY_KEY_PREFIX = "KVE";

/** The backend's rule for a control key prefix, the same as for a vulnerability key prefix. */
export const CONTROL_KEY_PREFIX_PATTERN = /^[A-Z][A-Z0-9]{1,9}$/;

/** The control key prefix in force for an organization that never set one. */
export const DEFAULT_CONTROL_KEY_PREFIX = "KCTL";

/** The backend's rule for a policy key prefix, the same as for a control key prefix. */
export const POLICY_KEY_PREFIX_PATTERN = /^[A-Z][A-Z0-9]{1,9}$/;

/** The policy key prefix in force for an organization that never set one. */
export const DEFAULT_POLICY_KEY_PREFIX = "KPOL";

/** The API's answer to a caller who cannot open the app whose settings it asked for. */
export const APP_ACCESS_DENIED = "APP_SEC_001";

// ── Request Schemas ─────────────────────────────────────────────────

/** Body of PUT /kazan/vulnerability-settings. */
export const kazanSettingsUpdateRequestSchema = z.object({
  vulnerabilityKeyPrefix: z.string(),
});

/**
 * Body of PUT /kazan/compliance/settings. The control key prefix is always
 * required; the policy key prefix is optional, and leaving it out keeps the
 * saved one.
 */
export const complianceSettingsUpdateRequestSchema = z.object({
  controlKeyPrefix: z.string(),
  policyKeyPrefix: z.string().optional(),
});

// ── Form Schema ─────────────────────────────────────────────────────

/**
 * The prefix as typed: surrounding spaces dropped and upper-cased before the
 * rule is checked, so a lower-case prefix is valid and saved in capitals.
 */
export const createKazanSettingsFormSchema = (t: (key: string) => string) =>
  z.object({
    vulnerabilityKeyPrefix: z
      .string()
      .trim()
      .toUpperCase()
      .regex(VULNERABILITY_KEY_PREFIX_PATTERN, t("vulnerabilityKeyPrefixInvalid")),
  });

/** The control key prefix as typed, trimmed and upper-cased as the vulnerability one is. */
export const createComplianceSettingsFormSchema = (t: (key: string) => string) =>
  z.object({
    controlKeyPrefix: z
      .string()
      .trim()
      .toUpperCase()
      .regex(CONTROL_KEY_PREFIX_PATTERN, t("controlKeyPrefixInvalid")),
  });

/** The policy key prefix as typed, trimmed and upper-cased as the control one is. */
export const createPolicyKeySettingsFormSchema = (t: (key: string) => string) =>
  z.object({
    policyKeyPrefix: z
      .string()
      .trim()
      .toUpperCase()
      .regex(POLICY_KEY_PREFIX_PATTERN, t("policyKeyPrefixInvalid")),
  });

// ── Response Schemas ────────────────────────────────────────────────

export const kazanSettingsSchema = z.object({
  vulnerabilityKeyPrefix: z.string(),
});

export const complianceSettingsSchema = z.object({
  controlKeyPrefix: z.string(),
  policyKeyPrefix: z.string(),
});

// ── Inferred Types ──────────────────────────────────────────────────

export type KazanSettings = z.infer<typeof kazanSettingsSchema>;
export type KazanSettingsUpdateRequest = z.infer<typeof kazanSettingsUpdateRequestSchema>;
export type KazanSettingsFormValues = z.infer<ReturnType<typeof createKazanSettingsFormSchema>>;
export type ComplianceSettings = z.infer<typeof complianceSettingsSchema>;
export type ComplianceSettingsUpdateRequest = z.infer<typeof complianceSettingsUpdateRequestSchema>;
export type ComplianceSettingsFormValues = z.infer<
  ReturnType<typeof createComplianceSettingsFormSchema>
>;
export type PolicyKeySettingsFormValues = z.infer<
  ReturnType<typeof createPolicyKeySettingsFormSchema>
>;
