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

/**
 * The Azure resource id of an Azure Backup vault (Microsoft.DataProtection),
 * as the portal shows it in the vault's JSON view or Properties. Compared
 * without regard to case, as Azure does. A vault name holds letters, digits
 * and `-`, 2 to 50 of them.
 */
export const BACKUP_VAULT_RESOURCE_ID_PATTERN =
  /^\/subscriptions\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\/resourceGroups\/[-\w.()]{1,90}\/providers\/Microsoft\.DataProtection\/backupVaults\/[a-z0-9-]{2,50}$/i;

/** A time of day as the server sends it, `HH:mm`. */
const TIME_OF_DAY_PATTERN = /^([01]\d|2[0-3]):[0-5]\d$/;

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
  /** A valid resource id, but not that of an Azure Backup vault (422). */
  notBackupVault: ["AZR_VAL_004"],
  /** Azure has no such server, or the connection cannot see it (404). */
  serverNotFound: ["AZR_NOT_003"],
  /** Azure has no such backup vault, or the connection cannot see it (404). */
  vaultNotFound: ["AZR_NOT_004"],
  /** Azure no longer has the vault's backup instance of a source; read from its `lastError` (404). */
  instanceNotFound: ["AZR_NOT_005"],
  /** The vault stopped being followed while it was added, because its last source was removed (404). */
  vaultNoLongerFollowed: ["KAZ_NOT_030"],
  /** Compliance evidence may cite only a completed backup run (409). */
  runNotCompleted: ["KAZ_STA_035"],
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

/**
 * The kinds of system a source can be, named after the protected resource:
 * an Azure PostgreSQL flexible server, or the blob service of a storage
 * account that an Azure Backup vault backs up.
 */
export const BackupSystemSchema = z.enum(["AZURE_POSTGRESQL_FLEXIBLE", "AZURE_STORAGE_BLOB"]);
export type BackupSystem = z.infer<typeof BackupSystemSchema>;
export const BackupSystem = BackupSystemSchema.enum;
export const BACKUP_SYSTEMS: readonly BackupSystem[] = BackupSystemSchema.options;

/**
 * Health of a source after its last check: PENDING before the first one,
 * HEALTHY with a recent backup and every protection on, NEEDS_ATTENTION when
 * a backup exists but something is wrong, NO_BACKUPS when none has finished
 * yet, FAILING when Kazan could not check Azure.
 */
export const BackupSourceStatusSchema = z.enum([
  "PENDING",
  "HEALTHY",
  "NEEDS_ATTENTION",
  "NO_BACKUPS",
  "FAILING",
]);
export type BackupSourceStatus = z.infer<typeof BackupSourceStatusSchema>;
export const BackupSourceStatus = BackupSourceStatusSchema.enum;
export const BACKUP_SOURCE_STATUSES: readonly BackupSourceStatus[] =
  BackupSourceStatusSchema.options;

/** Why a source holds its status; the first rule that applies wins on the server. */
export const BackupSourceStatusReasonSchema = z.enum([
  "NOT_CHECKED",
  "RECENT_BACKUP",
  "NO_BACKUPS",
  "LAST_RUN_FAILED",
  "LAST_BACKUP_TOO_OLD",
  "PROTECTION_OFF",
  "CONTAINER_NOT_COVERED",
  "CHECK_FAILED",
]);
export type BackupSourceStatusReason = z.infer<typeof BackupSourceStatusReasonSchema>;
export const BackupSourceStatusReason = BackupSourceStatusReasonSchema.enum;
export const BACKUP_SOURCE_STATUS_REASONS: readonly BackupSourceStatusReason[] =
  BackupSourceStatusReasonSchema.options;

/** Who started a run: Azure's schedule, or a person on demand. */
export const BackupRunStartedBySchema = z.enum(["SCHEDULED", "MANUAL"]);
export type BackupRunStartedBy = z.infer<typeof BackupRunStartedBySchema>;
export const BackupRunStartedBy = BackupRunStartedBySchema.enum;
export const BACKUP_RUN_STARTED_BY: readonly BackupRunStartedBy[] =
  BackupRunStartedBySchema.options;

/** Where a run stands; only a COMPLETED run counts as a backup. */
export const BackupRunStatusSchema = z.enum(["IN_PROGRESS", "COMPLETED", "FAILED"]);
export type BackupRunStatus = z.infer<typeof BackupRunStatusSchema>;
export const BackupRunStatus = BackupRunStatusSchema.enum;
export const BACKUP_RUN_STATUSES: readonly BackupRunStatus[] = BackupRunStatusSchema.options;

/**
 * What the add dialog follows: one PostgreSQL server, or a backup vault
 * whose every storage account then becomes a source. Client-only; each
 * choice calls its own endpoint.
 */
export const BackupSourceTargetSchema = z.enum(["POSTGRES", "VAULT"]);
export type BackupSourceTarget = z.infer<typeof BackupSourceTargetSchema>;
export const BackupSourceTarget = BackupSourceTargetSchema.enum;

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
export const BackupRunSortBySchema = z.enum([
  "startedAt",
  "finishedAt",
  "startedBy",
  "status",
  "externalName",
  "syncedAt",
]);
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

/** Body of following a backup vault; mirrors the server's `BackupVaultCreateRequest`. */
export const backupVaultCreateRequestSchema = z.object({
  connectionId: z.string().min(1),
  resourceId: z.string().regex(BACKUP_VAULT_RESOURCE_ID_PATTERN),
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
  startedBy: BackupRunStartedBySchema.optional(),
  status: BackupRunStatusSchema.optional(),
  /** Runs started at or after this instant. */
  startedFrom: instantSchema.optional(),
  /** Runs started before this instant (exclusive). */
  startedTo: instantSchema.optional(),
});

// ── Form Schema ─────────────────────────────────────────────────────

/**
 * Builds the add dialog's form schema with translated messages. `t` is the
 * `backupRuns` translator. `target` picks what is followed, and with it the
 * resource id the form expects; the name is used only for a PostgreSQL
 * server, since a vault names each source after its storage account. The
 * resource id is trimmed, since a copy from the portal often brings a space
 * or a line break along.
 */
export const createBackupSourceFormSchema = (t: (key: string) => string) =>
  z
    .object({
      target: BackupSourceTargetSchema,
      connectionId: z.string().min(1, t("errors.connectionRequired")),
      resourceId: z.string().trim().min(1, t("errors.resourceIdRequired")),
      name: z.string().trim().max(BACKUP_SOURCE_NAME_MAX_LENGTH, t("errors.nameTooLong")),
    })
    .superRefine((values, context) => {
      // An empty id gets only the "required" message, not a format one as well.
      if (values.resourceId === "") return;
      const isVault = values.target === BackupSourceTarget.VAULT;
      const pattern = isVault
        ? BACKUP_VAULT_RESOURCE_ID_PATTERN
        : POSTGRES_FLEXIBLE_RESOURCE_ID_PATTERN;
      if (!pattern.test(values.resourceId)) {
        context.addIssue({
          code: "custom",
          path: ["resourceId"],
          message: t(isVault ? "errors.vaultResourceIdFormat" : "errors.resourceIdFormat"),
        });
      }
    });

// ── Response Schemas ────────────────────────────────────────────────

/**
 * One source in the source list. `containerCount` and `vaultName` are null
 * for a PostgreSQL server; `schedulePeriod` is an ISO 8601 period such as
 * `P1D`, null for PostgreSQL.
 */
export const backupSourceListResponseSchema = z.object({
  id: z.string(),
  name: z.string(),
  system: BackupSystemSchema,
  resourceName: z.string(),
  status: BackupSourceStatusSchema,
  statusReason: BackupSourceStatusReasonSchema,
  lastError: z.string().nullable(),
  lastBackupAt: instantSchema.nullable(),
  lastSyncedAt: instantSchema.nullable(),
  retentionDays: z.number().int().nullable(),
  schedulePeriod: z.string().nullable(),
  containerCount: z.number().int().nullable(),
  vaultName: z.string().nullable(),
});

/** A container of a storage account source, and whether the vault copies it. */
export const backupSourceContainerSummaryResponseSchema = z.object({
  id: z.string(),
  name: z.string(),
  inVaultCopy: z.boolean(),
});

/**
 * One source with its connection, its protection settings and its
 * containers; the answer of the detail, create and sync calls. The
 * storage-account fields are null for a PostgreSQL server, and
 * `geoRedundant` and `earliestRestoreAt` are null for a storage account.
 * `scheduleTime` is a time of day in UTC (`HH:mm`), not an instant.
 */
export const backupSourceDetailResponseSchema = backupSourceListResponseSchema.extend({
  connectionId: z.string(),
  connectionName: z.string().nullable(),
  resourceId: z.string(),
  subscriptionId: z.string(),
  subscriptionName: z.string().nullable(),
  resourceGroup: z.string(),
  geoRedundant: z.boolean().nullable(),
  earliestRestoreAt: instantSchema.nullable(),
  vaultResourceGroup: z.string().nullable(),
  backupInstanceId: z.string().nullable(),
  vaultCopyEnabled: z.boolean().nullable(),
  autoProtectContainers: z.boolean().nullable(),
  pointInTimeRestoreDays: z.number().int().nullable(),
  versioningEnabled: z.boolean().nullable(),
  blobSoftDeleteDays: z.number().int().nullable(),
  containerSoftDeleteDays: z.number().int().nullable(),
  scheduleTime: z.string().regex(TIME_OF_DAY_PATTERN).nullable(),
  containers: z.array(backupSourceContainerSummaryResponseSchema),
  createdById: z.string().nullable(),
  createdAt: instantSchema,
  updatedAt: instantSchema,
});

/** A source named inside another answer. */
export const backupSourceSummaryResponseSchema = z.object({
  id: z.string(),
  name: z.string(),
});

/**
 * A followed backup vault, with only the sources the call added (possibly
 * none: the vault backs up nothing new, or its instances appear at the next
 * hourly check).
 */
export const backupVaultDetailResponseSchema = z.object({
  id: z.string(),
  name: z.string(),
  resourceId: z.string(),
  sources: z.array(backupSourceSummaryResponseSchema),
});

/**
 * One backup run. For PostgreSQL, Azure reports only the completion, so
 * `startedAt` equals `finishedAt` and `durationSeconds` is null. `finishedAt`
 * is null while the run is in progress; `errorCode` is Azure's code of a
 * failed run.
 */
export const backupRunListResponseSchema = z.object({
  id: z.string(),
  sourceId: z.string(),
  externalName: z.string(),
  startedBy: BackupRunStartedBySchema,
  status: BackupRunStatusSchema,
  startedAt: instantSchema,
  finishedAt: instantSchema.nullable(),
  durationSeconds: z.number().int().nullable(),
  errorCode: z.string().nullable(),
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
export type BackupVaultCreateRequest = z.infer<typeof backupVaultCreateRequestSchema>;
export type BackupSourceListParams = z.infer<typeof backupSourceListParamsSchema>;
export type BackupRunListParams = z.infer<typeof backupRunListParamsSchema>;
export type BackupSourceFormInput = z.input<ReturnType<typeof createBackupSourceFormSchema>>;
export type BackupSourceFormValues = z.output<ReturnType<typeof createBackupSourceFormSchema>>;
export type BackupSourceListResponse = z.infer<typeof backupSourceListResponseSchema>;
export type BackupSourceContainerSummaryResponse = z.infer<
  typeof backupSourceContainerSummaryResponseSchema
>;
export type BackupSourceDetailResponse = z.infer<typeof backupSourceDetailResponseSchema>;
export type BackupSourceSummaryResponse = z.infer<typeof backupSourceSummaryResponseSchema>;
export type BackupVaultDetailResponse = z.infer<typeof backupVaultDetailResponseSchema>;
export type BackupRunListResponse = z.infer<typeof backupRunListResponseSchema>;
export type AzureConnection = z.infer<typeof azureConnectionSchema>;
