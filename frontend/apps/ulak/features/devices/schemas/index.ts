import { z } from "zod";
import { instantSchema } from "@oba/shared/lib/date-schemas";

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

/** The fields the API sorts a Mac's command history by. */
export const DeviceCommandSortBySchema = z.enum([
  "createdAt",
  "sentAt",
  "completedAt",
  "status",
  "requestType",
]);
export type DeviceCommandSortBy = z.infer<typeof DeviceCommandSortBySchema>;

export const SortDirectionSchema = z.enum(["asc", "desc"]);
export type SortDirection = z.infer<typeof SortDirectionSchema>;

// ── Limits ──────────────────────────────────────────────────────────

/** One page of the list; the API takes at most 50. */
export const DEVICES_PAGE_SIZE = 25;

/** One page of a Mac's command history. */
export const DEVICE_COMMANDS_PAGE_SIZE = 20;

/** The backend's longest search, so the list never sends one it refuses. */
export const DEVICE_SEARCH_MAX_LENGTH = 100;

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
 * One row of the device list. Name, model and macOS version are null until
 * the Mac's first inventory; the suggested owner is the email the Mac
 * reports, never assigned on its own.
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

/** One Mac as its page shows it; the inventory fields are null until its first report. */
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
});
export type DeviceDetail = z.infer<typeof DeviceDetailSchema>;

/**
 * One MDM command of a Mac, without its payload or result. The requester is
 * null for a command Ulak queued on its own.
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
});
export type DeviceCommand = z.infer<typeof DeviceCommandSchema>;

/** The answer of an owner assignment. */
export const DeviceOwnerResultSchema = z.object({
  deviceId: z.string(),
  serialNumber: z.string(),
  owner: DeviceOwnerSchema.nullable(),
  suggestedOwnerEmail: z.string().nullable(),
});
export type DeviceOwnerResult = z.infer<typeof DeviceOwnerResultSchema>;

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
