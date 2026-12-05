import { describe, expect, test } from "bun:test";
import { BackupRunSortBySchema, backupRunListParamsSchema } from "../schemas";
import { DEFAULT_BACKUP_RUN_FILTERS, toBackupRunListParams } from "./backup-run-params";

describe("toBackupRunListParams", () => {
  test("the default filters ask for the first page, newest first", () => {
    expect(toBackupRunListParams(DEFAULT_BACKUP_RUN_FILTERS)).toEqual({
      page: 1,
      amount: 25,
      sortBy: "completedAt",
      sortDirection: "desc",
    });
  });

  test("the chosen sort and filters are sent", () => {
    expect(
      toBackupRunListParams({
        page: 2,
        amount: 10,
        sortBy: "externalName",
        sortDirection: "asc",
        sourceId: "s-1",
        kind: "FULL",
      })
    ).toEqual({
      page: 2,
      amount: 10,
      sortBy: "externalName",
      sortDirection: "asc",
      sourceId: "s-1",
      kind: "FULL",
    });
  });

  test("the default request passes the schema and sorts by a field the server offers", () => {
    const params = toBackupRunListParams(DEFAULT_BACKUP_RUN_FILTERS);
    expect(backupRunListParamsSchema.safeParse(params).success).toBe(true);
    expect(BackupRunSortBySchema.safeParse(params.sortBy).success).toBe(true);
  });
});
