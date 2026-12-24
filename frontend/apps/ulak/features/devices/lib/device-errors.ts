/** The device is missing, deleted or of another organization. */
export const DEVICE_NOT_FOUND = "DEV_NOT_001";

/** The chosen owner is not an active person of the device's organization. */
export const OWNER_NOT_FOUND = "DEV_NOT_002";

/** The baseline changed since it was read; the page reloads it before a new save. */
export const BASELINE_VERSION_OUTDATED = "DEV_STA_005";

/**
 * The message key, under `devices.actions`, for each refusal of a device
 * action the API names with a code; any other refusal shows the API's message.
 */
export const DEVICE_ACTION_ERROR_KEYS: Record<string, string> = {
  // The typed serial is not the Mac's own; nothing was queued.
  DEV_API_001: "serialMismatch",
  // No active enrollment, so no command can reach the Mac.
  DEV_STA_001: "noEnrollment",
  DEV_STA_004: "alreadyRetiring",
  // The Mac has not escrowed a recovery key.
  DEV_NOT_003: "noRecoveryKey",
  // No Apple connection to open the escrowed key with.
  APL_NOT_001: "noAppleConnection",
  // The organization's hourly budget for this kind of action is spent.
  GEN_API_004: "budgetSpent",
};
