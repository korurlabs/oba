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

export const SortDirectionSchema = z.enum(["asc", "desc"]);
export type SortDirection = z.infer<typeof SortDirectionSchema>;

// ── Limits ──────────────────────────────────────────────────────────

/** One page of the list; the API takes at most 50. */
export const DEVICES_PAGE_SIZE = 25;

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
