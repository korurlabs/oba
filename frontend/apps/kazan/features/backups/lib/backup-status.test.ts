import { describe, expect, test } from "bun:test";
import {
  BACKUP_RUN_STATUSES,
  BACKUP_SOURCE_STATUSES,
  type BackupSourceDetailResponse,
} from "../schemas";
import {
  backupRunErrorKey,
  backupRunStatusChipClass,
  backupStatusChipClass,
  backupStatusReasonKey,
  backupStatusTone,
  backupSystemTypeKey,
  geoRedundantKey,
  isStorageBlobSource,
  onOffKey,
  storageBlobProtection,
} from "./backup-status";

describe("backupStatusChipClass", () => {
  test("HEALTHY is green, NEEDS_ATTENTION and NO_BACKUPS amber, FAILING red, PENDING neutral", () => {
    expect(backupStatusChipClass("HEALTHY")).toContain("text-green-700");
    expect(backupStatusChipClass("NEEDS_ATTENTION")).toContain("text-amber-700");
    expect(backupStatusChipClass("NO_BACKUPS")).toContain("text-amber-600");
    expect(backupStatusChipClass("FAILING")).toContain("text-red-700");
    expect(backupStatusChipClass("PENDING")).toContain("text-muted-foreground");
  });

  test("every status has a class", () => {
    for (const status of BACKUP_SOURCE_STATUSES) {
      expect(backupStatusChipClass(status).length).toBeGreaterThan(0);
    }
  });
});

describe("backupStatusTone", () => {
  test("maps each status to its toast", () => {
    expect(backupStatusTone("HEALTHY")).toBe("success");
    expect(backupStatusTone("NEEDS_ATTENTION")).toBe("warning");
    expect(backupStatusTone("NO_BACKUPS")).toBe("warning");
    expect(backupStatusTone("FAILING")).toBe("error");
    expect(backupStatusTone("PENDING")).toBe("info");
  });
});

describe("message keys", () => {
  test("a reason and a system map to their keys", () => {
    expect(backupStatusReasonKey("LAST_RUN_FAILED")).toBe("reasons.LAST_RUN_FAILED");
    expect(backupSystemTypeKey("AZURE_STORAGE_BLOB")).toBe("types.AZURE_STORAGE_BLOB");
  });

  test("only a storage blob source counts as one", () => {
    expect(isStorageBlobSource({ system: "AZURE_STORAGE_BLOB" })).toBe(true);
    expect(isStorageBlobSource({ system: "AZURE_POSTGRESQL_FLEXIBLE" })).toBe(false);
  });
});

describe("backupRunStatusChipClass", () => {
  test("COMPLETED is green, FAILED red, IN_PROGRESS neutral, and every status has one", () => {
    expect(backupRunStatusChipClass("COMPLETED")).toContain("text-green-700");
    expect(backupRunStatusChipClass("FAILED")).toContain("text-red-700");
    expect(backupRunStatusChipClass("IN_PROGRESS")).toContain("text-muted-foreground");
    for (const status of BACKUP_RUN_STATUSES) {
      expect(backupRunStatusChipClass(status).length).toBeGreaterThan(0);
    }
  });
});

describe("backupRunErrorKey", () => {
  const has = (key: string) => key === "runErrors.UserErrorMissingRequiredPermissions";

  test("uses the code's own sentence when it has one", () => {
    expect(backupRunErrorKey("UserErrorMissingRequiredPermissions", has)).toBe(
      "runErrors.UserErrorMissingRequiredPermissions"
    );
  });

  test("falls back to the generic sentence for an unknown or missing code", () => {
    expect(backupRunErrorKey("SomethingNew", has)).toBe("runErrors.unknown");
    expect(backupRunErrorKey(null, has)).toBe("runErrors.unknown");
  });
});

describe("onOffKey and geoRedundantKey", () => {
  test("are on/yes, off/no, or null while unknown", () => {
    expect(onOffKey(true)).toBe("on");
    expect(onOffKey(false)).toBe("off");
    expect(onOffKey(null)).toBeNull();
    expect(geoRedundantKey(true)).toBe("yes");
    expect(geoRedundantKey(false)).toBe("no");
    expect(geoRedundantKey(null)).toBeNull();
  });
});

describe("storageBlobProtection", () => {
  const checked = {
    vaultCopyEnabled: true,
    versioningEnabled: false,
    pointInTimeRestoreDays: 7,
    blobSoftDeleteDays: null,
    containerSoftDeleteDays: 14,
  } as BackupSourceDetailResponse;

  test("reads each layer, a missing day count meaning off", () => {
    expect(storageBlobProtection(checked)).toEqual({
      vaultCopy: true,
      pointInTimeRestore: true,
      versioning: false,
      blobSoftDelete: false,
      containerSoftDelete: true,
    });
  });

  test("is unknown for every layer before the first check", () => {
    const unchecked = {
      vaultCopyEnabled: null,
      versioningEnabled: null,
      pointInTimeRestoreDays: null,
      blobSoftDeleteDays: null,
      containerSoftDeleteDays: null,
    } as BackupSourceDetailResponse;
    expect(Object.values(storageBlobProtection(unchecked))).toEqual([null, null, null, null, null]);
  });
});
