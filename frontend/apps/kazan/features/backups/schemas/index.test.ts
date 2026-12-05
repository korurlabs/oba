import { describe, expect, test } from "bun:test";
import {
  POSTGRES_FLEXIBLE_RESOURCE_ID_PATTERN,
  backupRunListParamsSchema,
  backupRunSchema,
  backupSourceListParamsSchema,
  backupSourceSchema,
  createBackupSourceFormSchema,
  subscriptionIdOf,
} from ".";

const t = (key: string) => key;
const form = createBackupSourceFormSchema(t);
const SUBSCRIPTION = "3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d";
const RESOURCE_ID = `/subscriptions/${SUBSCRIPTION}/resourceGroups/rg-prod_1.(eu)/providers/Microsoft.DBforPostgreSQL/flexibleServers/prod-db`;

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
      connectionId: "c1",
      resourceId: ` ${RESOURCE_ID}\n`,
      name: "",
    });
    expect(result.success).toBe(true);
    expect(result.data?.resourceId).toBe(RESOURCE_ID);
  });

  test("names each missing or malformed field", () => {
    expect(messages({ connectionId: "", resourceId: "", name: "" })).toEqual([
      "errors.connectionRequired",
      "errors.resourceIdRequired",
    ]);
    expect(messages({ connectionId: "c1", resourceId: "prod-db", name: "" })).toEqual([
      "errors.resourceIdFormat",
    ]);
    expect(
      messages({ connectionId: "c1", resourceId: RESOURCE_ID, name: "a".repeat(256) })
    ).toEqual(["errors.nameTooLong"]);
  });
});

describe("response schemas", () => {
  test("read a source before its first check, with nulls", () => {
    const result = backupSourceSchema.safeParse({
      id: "s1",
      connectionId: "c1",
      system: "AZURE_POSTGRESQL_FLEXIBLE",
      resourceId: RESOURCE_ID,
      subscriptionId: SUBSCRIPTION,
      resourceGroup: "rg",
      serverName: "prod-db",
      name: "Production",
      status: "PENDING",
      retentionDays: null,
      geoRedundant: null,
      earliestRestoreAt: null,
      lastBackupAt: null,
      lastSyncedAt: null,
      lastError: null,
      createdById: null,
      createdAt: "2026-12-01T09:30:00Z",
      updatedAt: "2026-12-01T09:30:00Z",
    });
    expect(result.success).toBe(true);
  });

  test("refuse an unknown run kind", () => {
    const run = {
      id: "r1",
      sourceId: "s1",
      externalName: "b1",
      kind: "FULL",
      completedAt: "2026-12-05T06:00:00Z",
      syncedAt: "2026-12-05T09:00:00Z",
    };
    expect(backupRunSchema.safeParse(run).success).toBe(true);
    expect(backupRunSchema.safeParse({ ...run, kind: "INCREMENTAL" }).success).toBe(false);
  });
});

describe("list params", () => {
  test("the run list takes a sort with asc or desc only", () => {
    const base = { page: 1, amount: 25, sortBy: "completedAt", sortDirection: "desc" };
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
