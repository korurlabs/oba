import { z } from "zod";

/**
 * Kazan's settings of an organization, read and set through
 * `/kazan/vulnerability-settings` with the organization in
 * `X-Organization-ID`. Reading needs the Kazan app; setting also needs ADMIN.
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

/** The API's answer to a caller who cannot open the app whose settings it asked for. */
export const APP_ACCESS_DENIED = "APP_SEC_001";

// ── Request Schemas ─────────────────────────────────────────────────

/** Body of PUT /kazan/vulnerability-settings. */
export const kazanSettingsUpdateRequestSchema = z.object({
  vulnerabilityKeyPrefix: z.string(),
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

// ── Response Schemas ────────────────────────────────────────────────

export const kazanSettingsSchema = z.object({
  vulnerabilityKeyPrefix: z.string(),
});

// ── Inferred Types ──────────────────────────────────────────────────

export type KazanSettings = z.infer<typeof kazanSettingsSchema>;
export type KazanSettingsUpdateRequest = z.infer<typeof kazanSettingsUpdateRequestSchema>;
export type KazanSettingsFormValues = z.infer<ReturnType<typeof createKazanSettingsFormSchema>>;
