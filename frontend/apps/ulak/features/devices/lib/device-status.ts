import type { DeviceCommandStatus, DeviceProfileState, DeviceStatus } from "../schemas";

type StatusVariant = "success" | "warning" | "muted" | "info" | "error";

/** Healthy reads green, an unfinished enrollment amber, a Mac no longer managed grey. */
export const DEVICE_STATUS_VARIANTS = {
  ENROLLED: "success",
  PENDING: "warning",
  UNENROLLED: "muted",
} as const satisfies Record<DeviceStatus, StatusVariant>;

/**
 * A command the Mac ran reads green, one on its way blue, one the Mac put off
 * amber, a failure red, and one given up grey.
 */
export const COMMAND_STATUS_VARIANTS = {
  QUEUED: "info",
  SENT: "info",
  ACKNOWLEDGED: "success",
  NOT_NOW: "warning",
  ERROR: "error",
  COMMAND_FORMAT_ERROR: "error",
  CANCELED: "muted",
  EXPIRED: "muted",
} as const satisfies Record<DeviceCommandStatus, StatusVariant>;

/**
 * A profile the Mac has in its current version reads green, an old version
 * amber, one the Mac does not have red, and one not reported yet grey.
 */
export const PROFILE_STATE_VARIANTS = {
  CURRENT: "success",
  OUTDATED: "warning",
  MISSING: "error",
  NOT_REPORTED: "muted",
} as const satisfies Record<DeviceProfileState, StatusVariant>;
