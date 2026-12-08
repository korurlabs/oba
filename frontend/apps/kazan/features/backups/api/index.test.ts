import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";

// The client is replaced by a recorder, so the test reads the path, the
// query and the body of each call.
type Call = {
  method: string;
  url: string;
  body?: unknown;
  config?: { params?: Record<string, unknown> };
};

const calls: Call[] = [];
const reply = { data: { success: true, data: null } };

const actualClient = { ...(await import("@/lib/api/client")) };

mock.module("@/lib/api/client", () => ({
  ...actualClient,
  api: {
    get: async (url: string, config?: Call["config"]) => {
      calls.push({ method: "GET", url, config });
      return reply;
    },
    post: async (url: string, body?: unknown, config?: Call["config"]) => {
      calls.push({ method: "POST", url, body, config });
      return reply;
    },
    delete: async (url: string, config?: Call["config"]) => {
      calls.push({ method: "DELETE", url, config });
      return reply;
    },
  },
}));

afterAll(() => {
  mock.module("@/lib/api/client", () => actualClient);
});

const api = await import("./index");

beforeEach(() => {
  calls.length = 0;
});

describe("backup API", () => {
  test("each call goes to its path", async () => {
    await api.listBackupSources({ sortBy: "name", sortDirection: "asc" });
    await api.getBackupSource("s-1");
    await api.createBackupSource({ connectionId: "c1", resourceId: "/subscriptions/x" });
    await api.createBackupVault({ connectionId: "c1", resourceId: "/subscriptions/v" });
    await api.syncBackupSource("s-1");
    await api.deleteBackupSource("s-1");
    await api.listBackupRuns({ page: 1, amount: 25, sortBy: "startedAt", sortDirection: "desc" });
    await api.listAzureConnections();

    expect(calls.map((call) => [call.method, call.url])).toEqual([
      ["GET", "/kazan/backup-sources"],
      ["GET", "/kazan/backup-sources/s-1"],
      ["POST", "/kazan/backup-sources"],
      ["POST", "/kazan/backup-vaults"],
      ["POST", "/kazan/backup-sources/s-1/sync"],
      ["DELETE", "/kazan/backup-sources/s-1"],
      ["GET", "/kazan/backup-runs"],
      ["GET", "/azure/connections"],
    ]);
  });

  test("create and vault create send the body as given, sync sends none", async () => {
    const body = { connectionId: "c1", resourceId: "/subscriptions/x", name: "Prod" };
    const vaultBody = { connectionId: "c1", resourceId: "/subscriptions/v" };
    await api.createBackupSource(body);
    await api.createBackupVault(vaultBody);
    await api.syncBackupSource("s-1");
    expect(calls[0]?.body).toEqual(body);
    expect(calls[1]?.body).toEqual(vaultBody);
    expect(calls[2]?.body).toBeUndefined();
  });

  test("list filters leave out empty values and the sort is sent", async () => {
    await api.listBackupSources({
      sortBy: "lastBackupAt",
      sortDirection: "desc",
      search: "",
      status: "FAILING",
    });
    await api.listBackupRuns({
      page: 2,
      amount: 10,
      sortBy: "startedBy",
      sortDirection: "asc",
      sourceId: "s-1",
      startedBy: undefined,
      status: "COMPLETED",
    });
    expect(calls[0]?.config?.params).toEqual({
      sortBy: "lastBackupAt",
      sortDirection: "desc",
      status: "FAILING",
    });
    expect(calls[1]?.config?.params).toEqual({
      page: 2,
      amount: 10,
      sortBy: "startedBy",
      sortDirection: "asc",
      sourceId: "s-1",
      status: "COMPLETED",
    });
  });
});
