import { describe, expect, test } from "bun:test";
import {
  BACKUP_VAULT_RESOURCE_ID_PATTERN,
  POSTGRES_FLEXIBLE_RESOURCE_ID_PATTERN,
  backupRunListParamsSchema,
  backupRunListResponseSchema,
  backupSourceDetailResponseSchema,
  backupSourceListParamsSchema,
  backupSourceListResponseSchema,
  backupVaultCreateRequestSchema,
  backupVaultDetailResponseSchema,
  createBackupSourceFormSchema,
  subscriptionIdOf,
} from ".";

const t = (key: string) => key;
const form = createBackupSourceFormSchema(t);
const SUBSCRIPTION = "00000000-0000-0000-0000-000000000000";
const RESOURCE_ID = `/subscriptions/${SUBSCRIPTION}/resourceGroups/rg-prod_1.(eu)/providers/Microsoft.DBforPostgreSQL/flexibleServers/prod-db`;
const VAULT_ID = `/subscriptions/${SUBSCRIPTION}/resourceGroups/backup/providers/Microsoft.DataProtection/backupVaults/contoso-backups`;

function messages(input: unknown): string[] {
  const result = form.safeParse(input);
  return result.success ? [] : result.error.issues.map((issue) => issue.message);
}

describe("POSTGRES_FLEXIBLE_RESOURCE_ID_PATTERN", () => {
  test("accepts a flexible server id, in any case", () => {
    expect(POSTGRES_FLEXIBLE_RESOURCE_ID_PATTERN.test(RESOURCE_ID)).toBe(true);
    expect(POSTGRES_FLEXIBLE_RESOURCE_ID_PATTERN.test(RESOURCE_ID.toLowerCase())).toBe(true);
    expect(POSTGRES_FLEXIBLE_RESOURCE_ID_PATTERN.test(RESOURCE_ID.toUpperCase())).toBe(true);
  });

  test("refuses other resources, a bad subscription and extra segments", () => {
    for (const id of [
      RESOURCE_ID.replace("flexibleServers", "servers"),
      RESOURCE_ID.replace("Microsoft.DBforPostgreSQL", "Microsoft.Sql"),
      RESOURCE_ID.replace(SUBSCRIPTION, "not-a-guid"),
      `${RESOURCE_ID}/databases/app`,
      `${RESOURCE_ID}/`,
      RESOURCE_ID.slice(1),
      "prod-db",
      "",
    ]) {
      expect(POSTGRES_FLEXIBLE_RESOURCE_ID_PATTERN.test(id)).toBe(false);
    }
  });

  test("refuses a resource group with a slash and a server name with an underscore", () => {
    expect(
      POSTGRES_FLEXIBLE_RESOURCE_ID_PATTERN.test(RESOURCE_ID.replace("prod-db", "prod_db"))
    ).toBe(false);
    expect(
      POSTGRES_FLEXIBLE_RESOURCE_ID_PATTERN.test(
        RESOURCE_ID.replace("rg-prod_1.(eu)", "rg/../other")
      )
    ).toBe(false);
  });
});

describe("BACKUP_VAULT_RESOURCE_ID_PATTERN", () => {
  test("accepts a backup vault id, in any case", () => {
    expect(BACKUP_VAULT_RESOURCE_ID_PATTERN.test(VAULT_ID)).toBe(true);
    expect(BACKUP_VAULT_RESOURCE_ID_PATTERN.test(VAULT_ID.toUpperCase())).toBe(true);
  });

  test("refuses a server id, a Recovery Services vault, a too long name and extra segments", () => {
    for (const id of [
      RESOURCE_ID,
      VAULT_ID.replace(
        "Microsoft.DataProtection/backupVaults",
        "Microsoft.RecoveryServices/vaults"
      ),
      VAULT_ID.replace("contoso-backups", "a".repeat(51)),
      VAULT_ID.replace("contoso-backups", "a"),
      `${VAULT_ID}/backupInstances/x`,
    ]) {
      expect(BACKUP_VAULT_RESOURCE_ID_PATTERN.test(id)).toBe(false);
    }
  });

  test("the vault request schema uses it", () => {
    expect(
      backupVaultCreateRequestSchema.safeParse({ connectionId: "c1", resourceId: VAULT_ID }).success
    ).toBe(true);
    expect(
      backupVaultCreateRequestSchema.safeParse({ connectionId: "c1", resourceId: RESOURCE_ID })
        .success
    ).toBe(false);
  });
});

describe("subscriptionIdOf", () => {
  test("reads the subscription, lower-cased", () => {
    expect(subscriptionIdOf(RESOURCE_ID.toUpperCase())).toBe(SUBSCRIPTION);
    expect(subscriptionIdOf(`  ${RESOURCE_ID}`)).toBe(SUBSCRIPTION);
  });

  test("is null without a subscription segment", () => {
    expect(subscriptionIdOf("prod-db")).toBeNull();
    expect(subscriptionIdOf("")).toBeNull();
  });
});

describe("createBackupSourceFormSchema", () => {
  test("accepts a pasted id with surrounding whitespace and trims it", () => {
    const result = form.safeParse({
      target: "POSTGRES",
      connectionId: "c1",
      resourceId: ` ${RESOURCE_ID}\n`,
      name: "",
    });
    expect(result.success).toBe(true);
    expect(result.data?.resourceId).toBe(RESOURCE_ID);
  });

  test("names each missing or malformed field", () => {
    const postgres = { target: "POSTGRES" };
    expect(messages({ ...postgres, connectionId: "", resourceId: "", name: "" })).toEqual([
      "errors.connectionRequired",
      "errors.resourceIdRequired",
    ]);
    expect(messages({ ...postgres, connectionId: "c1", resourceId: "prod-db", name: "" })).toEqual([
      "errors.resourceIdFormat",
    ]);
    expect(
      messages({ ...postgres, connectionId: "c1", resourceId: RESOURCE_ID, name: "a".repeat(256) })
    ).toEqual(["errors.nameTooLong"]);
  });

  test("checks the resource id against the chosen target", () => {
    expect(
      messages({ target: "VAULT", connectionId: "c1", resourceId: VAULT_ID, name: "" })
    ).toEqual([]);
    expect(
      messages({ target: "VAULT", connectionId: "c1", resourceId: RESOURCE_ID, name: "" })
    ).toEqual(["errors.vaultResourceIdFormat"]);
    expect(
      messages({ target: "POSTGRES", connectionId: "c1", resourceId: VAULT_ID, name: "" })
    ).toEqual(["errors.resourceIdFormat"]);
  });
});

const LIST_SOURCE = {
  id: "s1",
  name: "contosodocs",
  system: "AZURE_STORAGE_BLOB",
  resourceName: "contosodocs",
  status: "HEALTHY",
  statusReason: "RECENT_BACKUP",
  lastError: null,
  lastBackupAt: "2026-12-05T04:03:40Z",
  lastSyncedAt: "2026-12-05T09:15:00Z",
  retentionDays: 90,
  schedulePeriod: "P1D",
  containerCount: 5,
  vaultName: "contoso-backups",
};

describe("response schemas", () => {
  test("read a storage blob source in the list", () => {
    expect(backupSourceListResponseSchema.safeParse(LIST_SOURCE).success).toBe(true);
    expect(
      backupSourceListResponseSchema.safeParse({ ...LIST_SOURCE, status: "STALE" }).success
    ).toBe(false);
  });

  test("read a PostgreSQL source detail before its first check, with nulls", () => {
    const result = backupSourceDetailResponseSchema.safeParse({
      ...LIST_SOURCE,
      system: "AZURE_POSTGRESQL_FLEXIBLE",
      resourceName: "prod-db",
      status: "PENDING",
      statusReason: "NOT_CHECKED",
      lastBackupAt: null,
      lastSyncedAt: null,
      retentionDays: null,
      schedulePeriod: null,
      containerCount: null,
      vaultName: null,
      connectionId: "c1",
      connectionName: null,
      resourceId: RESOURCE_ID,
      subscriptionId: SUBSCRIPTION,
      subscriptionName: null,
      resourceGroup: "rg",
      geoRedundant: null,
      earliestRestoreAt: null,
      vaultResourceGroup: null,
      backupInstanceId: null,
      vaultCopyEnabled: null,
      autoProtectContainers: null,
      pointInTimeRestoreDays: null,
      versioningEnabled: null,
      blobSoftDeleteDays: null,
      containerSoftDeleteDays: null,
      scheduleTime: null,
      containers: [],
      createdById: null,
      createdAt: "2026-12-01T09:30:00Z",
      updatedAt: "2026-12-01T09:30:00Z",
    });
    expect(result.success).toBe(true);
  });

  test("read a storage blob detail with its containers and its UTC schedule time", () => {
    const detail = {
      ...LIST_SOURCE,
      connectionId: "c1",
      connectionName: "Contoso",
      resourceId:
        "/subscriptions/x/resourceGroups/rg/providers/Microsoft.Storage/storageAccounts/contosodocs",
      subscriptionId: SUBSCRIPTION,
      subscriptionName: "Production",
      resourceGroup: "rg",
      geoRedundant: null,
      earliestRestoreAt: null,
      vaultResourceGroup: "backup",
      backupInstanceId: `${VAULT_ID}/backupInstances/contosodocs`,
      vaultCopyEnabled: true,
      autoProtectContainers: true,
      pointInTimeRestoreDays: 7,
      versioningEnabled: true,
      blobSoftDeleteDays: 14,
      containerSoftDeleteDays: 14,
      scheduleTime: "04:00",
      containers: [{ id: "k1", name: "invoices", inVaultCopy: true }],
      createdById: null,
      createdAt: "2026-12-01T09:30:00Z",
      updatedAt: "2026-12-05T09:15:00Z",
    };
    expect(backupSourceDetailResponseSchema.safeParse(detail).success).toBe(true);
    expect(
      backupSourceDetailResponseSchema.safeParse({ ...detail, scheduleTime: "04:00:00" }).success
    ).toBe(false);
  });

  test("read a vault answer that added no source", () => {
    expect(
      backupVaultDetailResponseSchema.safeParse({
        id: "v1",
        name: "contoso-backups",
        resourceId: VAULT_ID,
        sources: [],
      }).success
    ).toBe(true);
  });

  test("read a run in progress and refuse an unknown status or starter", () => {
    const run = {
      id: "r1",
      sourceId: "s1",
      externalName: "job-1",
      startedBy: "SCHEDULED",
      status: "IN_PROGRESS",
      startedAt: "2026-12-05T04:00:12Z",
      finishedAt: null,
      durationSeconds: null,
      errorCode: null,
      syncedAt: "2026-12-05T04:15:00Z",
    };
    expect(backupRunListResponseSchema.safeParse(run).success).toBe(true);
    expect(backupRunListResponseSchema.safeParse({ ...run, status: "CANCELLED" }).success).toBe(
      false
    );
    expect(backupRunListResponseSchema.safeParse({ ...run, startedBy: "FULL" }).success).toBe(
      false
    );
  });
});

describe("list params", () => {
  test("the run list takes a sort with asc or desc only", () => {
    const base = { page: 1, amount: 25, sortBy: "startedAt", sortDirection: "desc" };
    expect(backupRunListParamsSchema.safeParse(base).success).toBe(true);
    expect(backupRunListParamsSchema.safeParse({ ...base, sortDirection: "up" }).success).toBe(
      false
    );
    expect(backupRunListParamsSchema.safeParse({ page: 1, amount: 25 }).success).toBe(false);
  });

  test("the source list takes a sort with asc or desc only", () => {
    const base = { sortBy: "name", sortDirection: "asc" };
    expect(backupSourceListParamsSchema.safeParse(base).success).toBe(true);
    expect(backupSourceListParamsSchema.safeParse({ ...base, sortDirection: "up" }).success).toBe(
      false
    );
    expect(backupSourceListParamsSchema.safeParse({}).success).toBe(false);
  });
});
