import { describe, expect, test } from "bun:test";
import {
  BackupRunSortBySchema,
  BackupSourceSortBySchema,
  backupRunListParamsSchema,
  backupSourceListParamsSchema,
} from "../schemas";
import {
  loadBackupRunFilterParams,
  loadBackupSourceFilterParams,
  toBackupRunListParams,
  toBackupSourceListParams,
} from "./backup-filter-params";

describe("toBackupRunListParams", () => {
  test("an empty URL asks for the first page, newest first, without filters", () => {
    expect(toBackupRunListParams(loadBackupRunFilterParams({}))).toEqual({
      page: 1,
      amount: 25,
      sortBy: "startedAt",
      sortDirection: "desc",
    });
  });

  test("carries the chosen sort, source and starter", () => {
    expect(
      toBackupRunListParams(
        loadBackupRunFilterParams({
          page: "2",
          amount: "10",
          sortBy: "externalName",
          sortDirection: "asc",
          sourceId: "s-1",
          startedBy: "MANUAL",
        })
      )
    ).toEqual({
      page: 2,
      amount: 10,
      sortBy: "externalName",
      sortDirection: "asc",
      sourceId: "s-1",
      startedBy: "MANUAL",
    });
  });

  test("drops a starter outside the enum and an empty source", () => {
    const params = toBackupRunListParams(loadBackupRunFilterParams({ startedBy: "FULL" }));
    expect(params.startedBy).toBeUndefined();
    expect(params.sourceId).toBeUndefined();
  });

  test("the default request passes the schema and sorts by a field the server offers", () => {
    const params = toBackupRunListParams(loadBackupRunFilterParams({}));
    expect(backupRunListParamsSchema.safeParse(params).success).toBe(true);
    expect(BackupRunSortBySchema.safeParse(params.sortBy).success).toBe(true);
  });
});

describe("toBackupSourceListParams", () => {
  test("an empty URL asks for the sources by name, A first", () => {
    expect(toBackupSourceListParams(loadBackupSourceFilterParams({}))).toEqual({
      sortBy: "name",
      sortDirection: "asc",
    });
  });

  test("reads its own keys, not the run list's", () => {
    expect(
      toBackupSourceListParams(
        loadBackupSourceFilterParams({
          sortBy: "startedBy",
          sourcesSortBy: "lastBackupAt",
          sourcesSortDirection: "desc",
        })
      )
    ).toEqual({ sortBy: "lastBackupAt", sortDirection: "desc" });
  });

  test("the default request passes the schema and sorts by a field the server offers", () => {
    const params = toBackupSourceListParams(loadBackupSourceFilterParams({}));
    expect(backupSourceListParamsSchema.safeParse(params).success).toBe(true);
    expect(BackupSourceSortBySchema.safeParse(params.sortBy).success).toBe(true);
  });
});
