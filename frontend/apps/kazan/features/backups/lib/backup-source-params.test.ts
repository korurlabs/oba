import { describe, expect, test } from "bun:test";
import { BackupSourceSortBySchema, backupSourceListParamsSchema } from "../schemas";
import { DEFAULT_BACKUP_SOURCE_SORT, toBackupSourceListParams } from "./backup-source-params";

describe("toBackupSourceListParams", () => {
  test("the default sort asks for the sources by name, A first", () => {
    expect(toBackupSourceListParams(DEFAULT_BACKUP_SOURCE_SORT)).toEqual({
      sortBy: "name",
      sortDirection: "asc",
    });
  });

  test("the chosen sort is sent", () => {
    expect(toBackupSourceListParams({ sortBy: "lastBackupAt", sortDirection: "desc" })).toEqual({
      sortBy: "lastBackupAt",
      sortDirection: "desc",
    });
  });

  test("the default request passes the schema and sorts by a field the server offers", () => {
    const params = toBackupSourceListParams(DEFAULT_BACKUP_SOURCE_SORT);
    expect(backupSourceListParamsSchema.safeParse(params).success).toBe(true);
    expect(BackupSourceSortBySchema.safeParse(params.sortBy).success).toBe(true);
  });
});
