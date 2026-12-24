import { z } from "zod";
import { dateOnlySchema, instantSchema } from "@oba/shared/lib/date-schemas";

/**
 * Devices: the organization's managed Macs, read by an OWNER or ADMIN through
 * `/devices` with the organization in `X-Organization-ID`.
 */

// ── Enum Schemas ────────────────────────────────────────────────────

/** Where a Mac stands in its management lifecycle. */
export const DeviceStatusSchema = z.enum(["PENDING", "ENROLLED", "UNENROLLED"]);
export type DeviceStatus = z.infer<typeof DeviceStatusSchema>;
export const DeviceStatus = DeviceStatusSchema.enum;

/** The fields the API sorts the list by; any other value would sort by serial number. */
export const DeviceSortBySchema = z.enum([
  "serialNumber",
  "name",
  "model",
  "osVersion",
  "status",
  "lastCheckInAt",
  "createdAt",
]);
export type DeviceSortBy = z.infer<typeof DeviceSortBySchema>;

/** Where one MDM command queued for a Mac stands, from the queue to the Mac's answer. */
export const DeviceCommandStatusSchema = z.enum([
  "QUEUED",
  "SENT",
  "ACKNOWLEDGED",
  "ERROR",
  "COMMAND_FORMAT_ERROR",
  "NOT_NOW",
  "CANCELED",
  "EXPIRED",
]);
export type DeviceCommandStatus = z.infer<typeof DeviceCommandStatusSchema>;
export const DeviceCommandStatus = DeviceCommandStatusSchema.enum;

/** The kind of MDM command. */
export const DeviceCommandRequestTypeSchema = z.enum([
  "DEVICE_INFORMATION",
  "SECURITY_INFO",
  "INSTALLED_APPLICATION_LIST",
  "PROFILE_LIST",
  "INSTALL_PROFILE",
  "REMOVE_PROFILE",
  "INSTALL_ENTERPRISE_APPLICATION",
  "DEVICE_LOCK",
  "ERASE_DEVICE",
  "DEVICE_CONFIGURED",
  "DECLARATIVE_MANAGEMENT",
  "ROTATE_FILEVAULT_KEY",
]);
export type DeviceCommandRequestType = z.infer<typeof DeviceCommandRequestTypeSchema>;
export const DeviceCommandRequestType = DeviceCommandRequestTypeSchema.enum;

/**
 * Where one of the organization's profiles stands on a Mac, against the Mac's
 * latest profile list: not listed, listed without a confirmed install of the
 * current version, current, or no list reported yet.
 */
export const DeviceProfileStateSchema = z.enum(["CURRENT", "OUTDATED", "MISSING", "NOT_REPORTED"]);
export type DeviceProfileState = z.infer<typeof DeviceProfileStateSchema>;
export const DeviceProfileState = DeviceProfileStateSchema.enum;

/** Where Ulak's last install or removal of a profile on the Mac stands. */
export const DeviceProfileInstallStatusSchema = z.enum([
  "INSTALL_PENDING",
  "INSTALLED",
  "INSTALL_FAILED",
  "REMOVE_PENDING",
  "REMOVED",
  "REMOVE_FAILED",
]);
export type DeviceProfileInstallStatus = z.infer<typeof DeviceProfileInstallStatusSchema>;
export const DeviceProfileInstallStatus = DeviceProfileInstallStatusSchema.enum;

/** The fields the API sorts a Mac's command history by. */
export const DeviceCommandSortBySchema = z.enum([
  "createdAt",
  "sentAt",
  "completedAt",
  "status",
  "requestType",
]);
export type DeviceCommandSortBy = z.infer<typeof DeviceCommandSortBySchema>;

/** A device rule of the organization's Kazan compliance checks that a Mac can fail. */
export const DeviceRuleKeySchema = z.enum([
  "FILEVAULT",
  "FILEVAULT_KEY_ESCROW",
  "FIREWALL",
  "OS_UPDATE",
  "OS_MINIMUM",
  "SIP",
  "GATEKEEPER",
  "CHECK_IN",
  "BASELINE_PROFILES",
  "MACOS_VULNERABILITIES",
  "APP_VULNERABILITIES",
]);
export type DeviceRuleKey = z.infer<typeof DeviceRuleKeySchema>;
export const DeviceRuleKey = DeviceRuleKeySchema.enum;

/** The priority of a Kazan ticket; findings are opened as P1. */
export const TicketPrioritySchema = z.enum([
  "LOWEST",
  "LOW",
  "MEDIUM",
  "P3",
  "HIGH",
  "HIGHEST",
  "P2",
  "P1",
]);
export type TicketPriority = z.infer<typeof TicketPrioritySchema>;
export const TicketPriority = TicketPrioritySchema.enum;

export const SortDirectionSchema = z.enum(["asc", "desc"]);
export type SortDirection = z.infer<typeof SortDirectionSchema>;

// ── Limits ──────────────────────────────────────────────────────────

/** One page of the list; the API takes at most 50. */
export const DEVICES_PAGE_SIZE = 25;

/** One page of a Mac's command history. */
export const DEVICE_COMMANDS_PAGE_SIZE = 20;

/** The backend's longest search, so the list never sends one it refuses. */
export const DEVICE_SEARCH_MAX_LENGTH = 100;

/** The backend's limits on a device action: the typed serial, the reason and the lock screen text. */
export const DEVICE_SERIAL_NUMBER_MAX_LENGTH = 64;
export const DEVICE_ACTION_REASON_MAX_LENGTH = 500;
export const DEVICE_LOCK_MESSAGE_MAX_LENGTH = 200;

/** The backend's bounds on the device baseline. */
export const BASELINE_SCREEN_LOCK_SECONDS = { min: 60, max: 3600 } as const;
export const BASELINE_PASSWORD_LENGTH = { min: 8, max: 64 } as const;
export const BASELINE_UPDATE_DEADLINE_DAYS = { min: 1, max: 30 } as const;
/** A macOS version of two or three parts, such as 14.0 or 15.1.2. */
export const BASELINE_MACOS_VERSION_PATTERN = /^[0-9]{1,2}(\.[0-9]{1,2}){1,2}$/;

// ── Response Schemas ────────────────────────────────────────────────

/** The person an admin assigned to the Mac. */
export const DeviceOwnerSchema = z.object({
  id: z.string(),
  firstName: z.string().nullable(),
  lastName: z.string().nullable(),
  email: z.string().nullable(),
});
export type DeviceOwner = z.infer<typeof DeviceOwnerSchema>;

/**
 * The Mac's software update state. The install state (Apple's own word, such
 * as `downloading`, kept verbatim) and the pending version are null when the
 * Mac did not report them; the target version and the deadline day come from
 * the organization's update enforcement and are null without one. The
 * deadline is a calendar day, the same for every viewer.
 */
export const DeviceUpdateSchema = z.object({
  installState: z.string().nullable(),
  pendingVersion: z.string().nullable(),
  targetVersion: z.string().nullable(),
  deadlineDay: dateOnlySchema.nullable(),
  collectedAt: instantSchema.nullable(),
});
export type DeviceUpdate = z.infer<typeof DeviceUpdateSchema>;

/**
 * One row of the device list. Name, model and macOS version are null until
 * the Mac's first inventory; the suggested owner is the email the Mac
 * reports, never assigned on its own. `fileVaultKeyMissing` is true when
 * FileVault is on and Ulak holds no recovery key, false when it is off or the
 * key is held, and null until the Mac reports FileVault. `update` is null when
 * the Mac never reported an update and the organization enforces none.
 */
export const DeviceListItemSchema = z.object({
  id: z.string(),
  serialNumber: z.string(),
  name: z.string().nullable(),
  model: z.string().nullable(),
  osVersion: z.string().nullable(),
  owner: DeviceOwnerSchema.nullable(),
  suggestedOwnerEmail: z.string().nullable(),
  status: DeviceStatusSchema,
  lastCheckInAt: instantSchema.nullable(),
  fileVaultKeyMissing: z.boolean().nullable(),
  update: DeviceUpdateSchema.nullable(),
});
export type DeviceListItem = z.infer<typeof DeviceListItemSchema>;

/** The identity the Mac answers under now, with the end of its certificate. */
export const DeviceEnrollmentSchema = z.object({
  id: z.string(),
  enrolledAt: instantSchema.nullable(),
  certificateNotAfter: instantSchema,
  awaitingConfiguration: z.boolean(),
});
export type DeviceEnrollment = z.infer<typeof DeviceEnrollmentSchema>;

/**
 * The security state the Mac last reported. Each flag is null when its answer
 * did not carry it, so an unknown state never reads as off.
 */
export const DeviceSecuritySchema = z.object({
  fileVaultEnabled: z.boolean().nullable(),
  firewallEnabled: z.boolean().nullable(),
  systemIntegrityProtectionEnabled: z.boolean().nullable(),
  collectedAt: instantSchema,
});
export type DeviceSecurity = z.infer<typeof DeviceSecuritySchema>;

/**
 * One Mac as its page shows it; the inventory fields are null until its first
 * report. `fileVaultKeyMissing` reads like the list's. `security` is null
 * before the Mac's first security answer; `belowMinimumMacos` is null when its
 * version is unknown or cannot be compared with the baseline's minimum.
 * `update` reads like the list's.
 */
export const DeviceDetailSchema = z.object({
  id: z.string(),
  serialNumber: z.string(),
  udid: z.string().nullable(),
  name: z.string().nullable(),
  model: z.string().nullable(),
  osVersion: z.string().nullable(),
  osBuild: z.string().nullable(),
  owner: DeviceOwnerSchema.nullable(),
  suggestedOwnerEmail: z.string().nullable(),
  status: DeviceStatusSchema,
  lastCheckInAt: instantSchema.nullable(),
  createdAt: instantSchema,
  activeEnrollment: DeviceEnrollmentSchema.nullable(),
  security: DeviceSecuritySchema.nullable(),
  belowMinimumMacos: z.boolean().nullable(),
  fileVaultKeyMissing: z.boolean().nullable(),
  update: DeviceUpdateSchema.nullable(),
});
export type DeviceDetail = z.infer<typeof DeviceDetailSchema>;

/** One error a Mac reported for a command, by Apple's error domain and code. */
export const DeviceCommandErrorSchema = z.object({
  errorDomain: z.string(),
  errorCode: z.number().int(),
});
export type DeviceCommandError = z.infer<typeof DeviceCommandErrorSchema>;

/**
 * One MDM command of a Mac, without its payload or result. The requester is
 * null for a command Ulak queued on its own. `errorCodes` lists the errors the
 * Mac reported in its order, and is empty when there were none or the stored
 * errors could not be read.
 */
export const DeviceCommandSchema = z.object({
  id: z.string(),
  requestType: DeviceCommandRequestTypeSchema,
  status: DeviceCommandStatusSchema,
  requestedBy: DeviceOwnerSchema.nullable(),
  createdAt: instantSchema,
  sentAt: instantSchema.nullable(),
  completedAt: instantSchema.nullable(),
  errorReported: z.boolean(),
  errorCodes: z.array(DeviceCommandErrorSchema),
});
export type DeviceCommand = z.infer<typeof DeviceCommandSchema>;

/**
 * One profile the Mac is expected to have. The install values are null for a
 * profile Ulak never queued for the Mac; the report time is null until the
 * Mac first lists its profiles.
 */
export const DeviceProfileStatusSchema = z.object({
  profileId: z.string(),
  identifier: z.string(),
  displayName: z.string(),
  version: z.number().int(),
  state: DeviceProfileStateSchema,
  installStatus: DeviceProfileInstallStatusSchema.nullable(),
  installedVersion: z.number().int().nullable(),
  reportedAt: instantSchema.nullable(),
});
export type DeviceProfileStatus = z.infer<typeof DeviceProfileStatusSchema>;

/**
 * One open finding of a Mac: the Kazan ticket opened for a device rule it
 * fails. The ticket key addresses the ticket's page in Kazan. The rule key is
 * a plain string, not the rule enum, so it admits a key this app does not know
 * yet: Kazan can add a rule before this app has a label for it, and the panel
 * then shows that key as it arrives instead of a missing-translation fallback.
 */
export const DeviceFindingSchema = z.object({
  ticketKey: z.string(),
  title: z.string(),
  ruleKey: z.string(),
  priority: TicketPrioritySchema,
  openedAt: instantSchema,
});
export type DeviceFinding = z.infer<typeof DeviceFindingSchema>;

/**
 * A Mac's compliance as Kazan sees it: its open findings, oldest first, and
 * their count. A Mac without open findings passes every rule Kazan last
 * checked it against. A finding is open while its ticket is not done.
 */
export const DeviceComplianceSchema = z.object({
  deviceId: z.string(),
  openFindingCount: z.number().int().min(0),
  openFindings: z.array(DeviceFindingSchema),
});
export type DeviceCompliance = z.infer<typeof DeviceComplianceSchema>;

/** The answer of an owner assignment. */
export const DeviceOwnerResultSchema = z.object({
  deviceId: z.string(),
  serialNumber: z.string(),
  owner: DeviceOwnerSchema.nullable(),
  suggestedOwnerEmail: z.string().nullable(),
});
export type DeviceOwnerResult = z.infer<typeof DeviceOwnerResultSchema>;

/** The answer of a lock, erase or retirement: the command queued for the Mac. */
export const DeviceActionResultSchema = z.object({
  deviceId: z.string(),
  serialNumber: z.string(),
  commandUuid: z.string(),
  requestType: DeviceCommandRequestTypeSchema,
  status: DeviceCommandStatusSchema,
  deadlineAt: instantSchema,
});
export type DeviceActionResult = z.infer<typeof DeviceActionResultSchema>;

/** A Mac's FileVault recovery key; held only while the reveal dialog is open. */
export const DeviceFileVaultKeySchema = z.object({
  deviceId: z.string(),
  serialNumber: z.string(),
  recoveryKey: z.string(),
  escrowedAt: instantSchema,
});
export type DeviceFileVaultKey = z.infer<typeof DeviceFileVaultKeySchema>;

/**
 * The security settings every managed Mac of the organization must meet.
 * Version 0 and a null change time mean the organization follows the
 * defaults; the editor's names are null when no editor is known.
 */
export const DeviceBaselineSchema = z.object({
  fileVaultRequired: z.boolean(),
  firewallEnabled: z.boolean(),
  screenLockSeconds: z.number().int(),
  minimumPasswordLength: z.number().int(),
  updateDeadlineDays: z.number().int(),
  minimumMacosVersion: z.string(),
  updatedAt: instantSchema.nullable(),
  updatedById: z.string().nullable(),
  updatedByFirstName: z.string().nullable(),
  updatedByLastName: z.string().nullable(),
  version: z.number().int().min(0),
});
export type DeviceBaseline = z.infer<typeof DeviceBaselineSchema>;

// ── Request Schemas ─────────────────────────────────────────────────

/** The query of GET /devices; an empty filter is left out. */
export const DeviceQueryRequestSchema = z.object({
  page: z.number().int().min(1),
  amount: z.number().int().min(1).max(50),
  sortBy: DeviceSortBySchema,
  sortDirection: SortDirectionSchema,
  search: z.string().max(DEVICE_SEARCH_MAX_LENGTH).optional(),
  status: DeviceStatusSchema.optional(),
  ownerUserId: z.string().optional(),
});
export type DeviceQueryRequest = z.infer<typeof DeviceQueryRequestSchema>;

/** The query of GET /devices/{deviceId}/commands. */
export const DeviceCommandQueryRequestSchema = z.object({
  page: z.number().int().min(1),
  amount: z.number().int().min(1).max(50),
  sortBy: DeviceCommandSortBySchema,
  sortDirection: SortDirectionSchema,
});
export type DeviceCommandQueryRequest = z.infer<typeof DeviceCommandQueryRequestSchema>;

/** The body of PUT /devices/{deviceId}/owner. */
export const DeviceOwnerUpdateRequestSchema = z.object({
  ownerUserId: z.string(),
});
export type DeviceOwnerUpdateRequest = z.infer<typeof DeviceOwnerUpdateRequestSchema>;

/** The body of POST /devices/{deviceId}/erase and /retire: the serial typed back and why. */
export const DeviceActionRequestSchema = z.object({
  serialNumber: z.string().max(DEVICE_SERIAL_NUMBER_MAX_LENGTH),
  reason: z.string().max(DEVICE_ACTION_REASON_MAX_LENGTH),
});
export type DeviceActionRequest = z.infer<typeof DeviceActionRequestSchema>;

/** The body of POST /devices/{deviceId}/lock; the message is left out for none. */
export const DeviceLockRequestSchema = DeviceActionRequestSchema.extend({
  message: z.string().max(DEVICE_LOCK_MESSAGE_MAX_LENGTH).optional(),
});
export type DeviceLockRequest = z.infer<typeof DeviceLockRequestSchema>;

/** The body of POST /devices/{deviceId}/filevault-key/reveal. */
export const DeviceSecretRevealRequestSchema = z.object({
  reason: z.string().max(DEVICE_ACTION_REASON_MAX_LENGTH),
});
export type DeviceSecretRevealRequest = z.infer<typeof DeviceSecretRevealRequestSchema>;

/** The body of PUT /device-baseline: every setting, with the version the change is based on. */
export const DeviceBaselineUpdateRequestSchema = z.object({
  fileVaultRequired: z.boolean(),
  firewallEnabled: z.boolean(),
  screenLockSeconds: z
    .number()
    .int()
    .min(BASELINE_SCREEN_LOCK_SECONDS.min)
    .max(BASELINE_SCREEN_LOCK_SECONDS.max),
  minimumPasswordLength: z
    .number()
    .int()
    .min(BASELINE_PASSWORD_LENGTH.min)
    .max(BASELINE_PASSWORD_LENGTH.max),
  updateDeadlineDays: z
    .number()
    .int()
    .min(BASELINE_UPDATE_DEADLINE_DAYS.min)
    .max(BASELINE_UPDATE_DEADLINE_DAYS.max),
  minimumMacosVersion: z.string().regex(BASELINE_MACOS_VERSION_PATTERN),
  version: z.number().int().min(0),
});
export type DeviceBaselineUpdateRequest = z.infer<typeof DeviceBaselineUpdateRequestSchema>;

// ── Form Schemas ────────────────────────────────────────────────────

/**
 * The owner dialog: one active member of the organization. `t` is scoped to
 * the devices messages, like the translator of every other form schema.
 */
export const deviceOwnerFormSchema = (t: (key: string) => string) =>
  z.object({
    ownerUserId: z.guid(t("detail.ownerRequired")),
  });
export type DeviceOwnerFormValues = z.infer<ReturnType<typeof deviceOwnerFormSchema>>;

/**
 * The confirmation of a lock, erase or retirement. The serial must be the
 * Mac's own, compared like the API does (trimmed, case ignored), so a typo is
 * caught before anything is sent. The reason is required and audited.
 */
export const deviceActionFormSchema = (t: (key: string) => string, serialNumber: string) =>
  z.object({
    serialNumber: z
      .string()
      .trim()
      .refine((typed) => typed.toUpperCase() === serialNumber.toUpperCase(), {
        message: t("actions.serialMismatch"),
      }),
    reason: z
      .string()
      .trim()
      .min(1, t("actions.reasonRequired"))
      .max(DEVICE_ACTION_REASON_MAX_LENGTH, t("actions.reasonTooLong")),
    message: z.string().trim().max(DEVICE_LOCK_MESSAGE_MAX_LENGTH, t("actions.messageTooLong")),
  });
export type DeviceActionFormValues = z.infer<ReturnType<typeof deviceActionFormSchema>>;

/** The reason asked before a FileVault recovery key is shown; it is audited. */
export const deviceRevealFormSchema = (t: (key: string) => string) =>
  z.object({
    reason: z
      .string()
      .trim()
      .min(1, t("actions.reasonRequired"))
      .max(DEVICE_ACTION_REASON_MAX_LENGTH, t("actions.reasonTooLong")),
  });
export type DeviceRevealFormValues = z.infer<ReturnType<typeof deviceRevealFormSchema>>;

/** A whole number within the backend's bounds, with one message for the range. */
const boundedInteger = (bounds: { min: number; max: number }, message: string) =>
  z.number(message).int(message).min(bounds.min, message).max(bounds.max, message);

/**
 * The baseline form: the six settings within the backend's bounds, so an
 * out-of-range value is caught before it is sent. The version travels
 * outside the form, from the baseline last read.
 */
export const deviceBaselineFormSchema = (
  t: (key: string, values?: Record<string, number>) => string
) =>
  z.object({
    fileVaultRequired: z.boolean(),
    firewallEnabled: z.boolean(),
    screenLockSeconds: boundedInteger(
      BASELINE_SCREEN_LOCK_SECONDS,
      t("policy.range", { ...BASELINE_SCREEN_LOCK_SECONDS })
    ),
    minimumPasswordLength: boundedInteger(
      BASELINE_PASSWORD_LENGTH,
      t("policy.range", { ...BASELINE_PASSWORD_LENGTH })
    ),
    updateDeadlineDays: boundedInteger(
      BASELINE_UPDATE_DEADLINE_DAYS,
      t("policy.range", { ...BASELINE_UPDATE_DEADLINE_DAYS })
    ),
    minimumMacosVersion: z
      .string()
      .trim()
      .regex(BASELINE_MACOS_VERSION_PATTERN, t("policy.macosVersionFormat")),
  });
export type DeviceBaselineFormValues = z.infer<ReturnType<typeof deviceBaselineFormSchema>>;
