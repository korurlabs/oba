import { describe, expect, test } from "bun:test";
import { BACKUP_SOURCE_STATUSES } from "../schemas";
import { backupStatusChipClass, backupStatusTone, geoRedundantKey } from "./backup-status";

describe("backupStatusChipClass", () => {
  test("HEALTHY is green, STALE amber, FAILING red, PENDING neutral", () => {
    expect(backupStatusChipClass("HEALTHY")).toContain("text-green-700");
    expect(backupStatusChipClass("STALE")).toContain("text-amber-700");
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
    expect(backupStatusTone("STALE")).toBe("warning");
    expect(backupStatusTone("FAILING")).toBe("error");
    expect(backupStatusTone("PENDING")).toBe("info");
  });
});

describe("geoRedundantKey", () => {
  test("is yes, no, or null while unknown", () => {
    expect(geoRedundantKey(true)).toBe("yes");
    expect(geoRedundantKey(false)).toBe("no");
    expect(geoRedundantKey(null)).toBeNull();
  });
});
