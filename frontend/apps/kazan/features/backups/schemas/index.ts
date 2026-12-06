import { z } from "zod";
import { instantSchema } from "@oba/shared/lib/date-schemas";

// ── Limits ──────────────────────────────────────────────────────────

/** Longest display name of a source; mirrors the server's column. */
export const BACKUP_SOURCE_NAME_MAX_LENGTH = 255;

/** Rows per page of the run list. */
export const BACKUP_RUN_PAGE_SIZE_OPTIONS = [10, 25, 50];
export const BACKUP_RUN_DEFAULT_PAGE_SIZE = 25;

/**
 * The Azure resource id of a PostgreSQL flexible server, as the portal shows
 * it in the server's JSON view or Properties. Azure compares resource ids
 * without regard to case, so the check does too. A resource group holds
 * letters, digits, `-`, `_`, `.` and parentheses; a server name holds
 * letters, digits and `-`, 3 to 63 of them.
 */
export const POSTGRES_FLEXIBLE_RESOURCE_ID_PATTERN =
  /^\/subscriptions\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\/resourceGroups\/[-\w.()]{1,90}\/providers\/Microsoft\.DBforPostgreSQL\/flexibleServers\/[a-z0-9-]{3,63}$/i;

/** The subscription id inside a resource id, lower-cased, or null when the id has none. */
export function subscriptionIdOf(resourceId: string): string | null {
  const match = /^\/subscriptions\/([^/]+)\//i.exec(resourceId.trim());
  return match?.[1] ? match[1].toLowerCase() : null;
}

// ── Error Codes ─────────────────────────────────────────────────────

/**
 * Refusals of a backup call that the client names in its own words, by the
 * server's error code. The backup module answers for its own sources (KAZ_*);
 * the checks of the Azure connection and the resource come from the Azure
 * module (AZR_*). Several codes can share a key.
 */
export const BACKUP_ERROR_CODES = {
  /** The member's role is too low: a guest for any call, a member for a write (403). */
  notAllowed: ["ORG_SEC_003"],
  /** The source is gone, or belongs to another organization (404). */
  sourceNotFound: ["KAZ_NOT_023"],
  /** The chosen Azure connection is gone (404). */
  connectionNotFound: ["AZR_NOT_001"],
  /** The chosen Azure connection is not CONNECTED (409). */
  connectionNotConnected: ["AZR_STA_001"],
  /** The connection could not read the resource's subscription at its last check (409). */
  subscriptionNotListed: ["AZR_STA_006"],
  /** The organization already follows this server (409). */
  duplicate: ["KAZ_STA_024"],
  /** The organization already has a source with this name (409). */
  nameDuplicate: ["KAZ_STA_025"],
  /** Not a valid resource id, or not that of a PostgreSQL flexible server (422). */
  invalidResourceId: ["AZR_VAL_002", "AZR_VAL_003"],
  /** Azure has no such server, or the connection cannot see it (404). */
  serverNotFound: ["AZR_NOT_003"],
  /** Azure refused the identity of the connection (502). */
  azureRefused: ["AZR_UPS_006"],
  /** Entra ID refused the token exchange of the connection (502). */
  tokenRefused: ["AZR_UPS_009"],
  /** Azure Resource Manager did not answer, or answered unreadably (502). */
  azureUnreachable: ["AZR_UPS_005", "AZR_UPS_008"],
  /** Azure Resource Manager is limiting requests (503). */
  azureRateLimited: ["AZR_UPS_007"],
} as const satisfies Record<string, readonly string[]>;

// ── Enum Schemas ────────────────────────────────────────────────────

/** The kinds of system a source can be; only Azure PostgreSQL flexible servers for now. */
export const BackupSystemSchema = z.enum(["AZURE_POSTGRESQL_FLEXIBLE"]);
export type BackupSystem = z.infer<typeof BackupSystemSchema>;

/**
 * Health of a source after its last check: PENDING before the first one,
 * HEALTHY with a recent backup, STALE when the last backup is too old,
 * FAILING when Azure refused the last check.
 */
export const BackupSourceStatusSchema = z.enum(["PENDING", "HEALTHY", "STALE", "FAILING"]);
export type BackupSourceStatus = z.infer<typeof BackupSourceStatusSchema>;
export const BackupSourceStatus = BackupSourceStatusSchema.enum;
export const BACKUP_SOURCE_STATUSES: readonly BackupSourceStatus[] =
  BackupSourceStatusSchema.options;

export const BackupRunKindSchema = z.enum(["FULL", "ON_DEMAND", "OTHER"]);
export type BackupRunKind = z.infer<typeof BackupRunKindSchema>;
export const BACKUP_RUN_KINDS: readonly BackupRunKind[] = BackupRunKindSchema.options;

/** The directions the server sorts a list in. */
export const BackupSortDirectionSchema = z.enum(["asc", "desc"]);
export type BackupSortDirection = z.infer<typeof BackupSortDirectionSchema>;

/** The `sortBy` values the source list accepts; any other value sorts by name. */
export const BackupSourceSortBySchema = z.enum([
  "name",
  "status",
  "lastBackupAt",
  "lastSyncedAt",
  "retentionDays",
  "createdAt",
]);
export type BackupSourceSortBy = z.infer<typeof BackupSourceSortBySchema>;

/** The `sortBy` values the run list accepts; any other value sorts newest first. */
export const BackupRunSortBySchema = z.enum(["completedAt", "kind", "externalName", "syncedAt"]);
export type BackupRunSortBy = z.infer<typeof BackupRunSortBySchema>;

/** Status of an Azure connection; only a CONNECTED one can hold a backup source. */
export const AzureConnectionStatusSchema = z.enum(["PENDING", "CONNECTED", "FAILING"]);
export type AzureConnectionStatus = z.infer<typeof AzureConnectionStatusSchema>;

// ── Request Schemas ─────────────────────────────────────────────────

/** Body of adding a source; a missing name lets the server use the server's name. */
export const backupSourceRequestSchema = z.object({
  connectionId: z.string().min(1),
  resourceId: z.string().regex(POSTGRES_FLEXIBLE_RESOURCE_ID_PATTERN),
  name: z.string().max(BACKUP_SOURCE_NAME_MAX_LENGTH).optional(),
});

/**
 * Query of the source list, which is not paged. The server sorts it; a
 * missing filter does not narrow it.
 */
export const backupSourceListParamsSchema = z.object({
  sortBy: z.string(),
  sortDirection: BackupSortDirectionSchema,
  search: z.string().optional(),
  status: BackupSourceStatusSchema.optional(),
  connectionId: z.string().optional(),
  system: BackupSystemSchema.optional(),
});

/**
 * Query of the run list. `page` is 1-based; `amount` is the page size, and
 * the server sorts by `sortBy` and `sortDirection`, as on every list that
 * extends the server's `QueryRequest`.
 */
export const backupRunListParamsSchema = z.object({
  page: z.number().int().min(1),
  amount: z.number().int().min(1).max(50),
  sortBy: z.string(),
  sortDirection: BackupSortDirectionSchema,
  sourceId: z.string().optional(),
  kind: BackupRunKindSchema.optional(),
  completedFrom: instantSchema.optional(),
  completedTo: instantSchema.optional(),
});

// ── Form Schema ─────────────────────────────────────────────────────

/**
 * Builds the add-source form schema with translated messages. `t` is the
 * `backupRuns` translator. The resource id is trimmed, since a copy from the
 * portal often brings a space or a line break along.
 */
export const createBackupSourceFormSchema = (t: (key: string) => string) =>
  z.object({
    connectionId: z.string().min(1, t("errors.connectionRequired")),
    resourceId: z
      .string()
      .trim()
      .min(1, t("errors.resourceIdRequired"))
      // An empty id gets only the "required" message, not this one as well.
      .refine(
        (value) => value === "" || POSTGRES_FLEXIBLE_RESOURCE_ID_PATTERN.test(value),
        t("errors.resourceIdFormat")
      ),
    name: z.string().trim().max(BACKUP_SOURCE_NAME_MAX_LENGTH, t("errors.nameTooLong")),
  });

// ── Response Schemas ────────────────────────────────────────────────

export const backupSourceSchema = z.object({
  id: z.string(),
  connectionId: z.string(),
  connectionName: z.string().nullish(),
  system: BackupSystemSchema,
  resourceId: z.string(),
  subscriptionId: z.string(),
  resourceGroup: z.string(),
  serverName: z.string(),
  name: z.string(),
  status: BackupSourceStatusSchema,
  retentionDays: z.number().nullable(),
  geoRedundant: z.boolean().nullable(),
  earliestRestoreAt: instantSchema.nullable(),
  lastBackupAt: instantSchema.nullable(),
  lastSyncedAt: instantSchema.nullable(),
  lastError: z.string().nullable(),
  createdById: z.string().nullable(),
  createdAt: instantSchema,
  updatedAt: instantSchema,
});

export const backupRunSchema = z.object({
  id: z.string(),
  sourceId: z.string(),
  externalName: z.string(),
  kind: BackupRunKindSchema,
  completedAt: instantSchema,
  syncedAt: instantSchema,
});

/** The fields of an Azure connection the add dialog reads; the API sends more. */
export const azureConnectionSchema = z.object({
  id: z.string(),
  name: z.string(),
  tenantId: z.string(),
  status: AzureConnectionStatusSchema,
  subscriptions: z.array(
    z.object({
      subscriptionId: z.string(),
      displayName: z.string().nullish(),
      state: z.string().nullish(),
    })
  ),
});

// ── Inferred Types ──────────────────────────────────────────────────

export type BackupSourceRequest = z.infer<typeof backupSourceRequestSchema>;
export type BackupSourceListParams = z.infer<typeof backupSourceListParamsSchema>;
export type BackupRunListParams = z.infer<typeof backupRunListParamsSchema>;
export type BackupSourceFormInput = z.input<ReturnType<typeof createBackupSourceFormSchema>>;
export type BackupSourceFormValues = z.output<ReturnType<typeof createBackupSourceFormSchema>>;
export type BackupSource = z.infer<typeof backupSourceSchema>;
export type BackupRun = z.infer<typeof backupRunSchema>;
export type AzureConnection = z.infer<typeof azureConnectionSchema>;
