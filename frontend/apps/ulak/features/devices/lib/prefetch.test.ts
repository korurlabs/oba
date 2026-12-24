import { afterAll, afterEach, beforeEach, describe, expect, mock, spyOn, test } from "bun:test";
import { QueryClient } from "@tanstack/react-query";
import { DEVICE_KEYS } from "../hooks/query-keys";
import type { DeviceCommandQueryRequest, DeviceQueryRequest } from "../schemas";

// The api calls are stand-ins that answer or fail per test.
let profilesError: unknown;
let profileCalls: string[][];
let findingsError: unknown;
let listedDevices: { id: string }[];
let complianceError: unknown;
let complianceCalls: [string, string[]][];
// The logged failures are read from a stand-in: a test file that loads
// next/server earlier leaves a console.error that needs a request scope.
let logged: ReturnType<typeof spyOn<Console, "error">>;

const DEVICE = { id: "dev-1" };
const COMMANDS = [{ id: "cmd-1" }];
const PROFILES = [{ profileId: "prof-1", state: "CURRENT" }];
const FINDINGS = { deviceId: "dev-1", openFindingCount: 0, openFindings: [] };
const COMPLIANCE = [{ deviceId: "dev-1", openFindingCount: 0, openFindings: [] }];

// Copies, not the namespaces: mock.module rewrites a loaded module in place.
const actualApi = { ...(await import("../api")) };

mock.module("../api", () => ({
  ...actualApi,
  getDevice: async () => ({ success: true, data: DEVICE }),
  listDeviceCommands: async () => ({ success: true, data: COMMANDS }),
  listDeviceProfiles: async (organizationId: string, deviceId: string) => {
    profileCalls.push([organizationId, deviceId]);
    if (profilesError) throw profilesError;
    return { success: true, data: PROFILES };
  },
  getDeviceFindings: async () => {
    if (findingsError) throw findingsError;
    return { success: true, data: FINDINGS };
  },
  listDevices: async () => ({ success: true, data: listedDevices }),
  listDeviceFindings: async (organizationId: string, deviceIds: string[]) => {
    complianceCalls.push([organizationId, deviceIds]);
    if (complianceError) throw complianceError;
    return { success: true, data: COMPLIANCE };
  },
}));

afterAll(() => {
  mock.module("../api", () => actualApi);
});

const { prefetchDevicePage, prefetchDevices } = await import("./prefetch");

const ORG = "org-1";
const DEVICE_ID = "dev-1";
const COMMAND_QUERY: DeviceCommandQueryRequest = {
  page: 1,
  amount: 20,
  sortBy: "createdAt",
  sortDirection: "desc",
};
const DEVICE_QUERY: DeviceQueryRequest = {
  page: 1,
  amount: 20,
  sortBy: "serialNumber",
  sortDirection: "asc",
};

beforeEach(() => {
  profilesError = undefined;
  profileCalls = [];
  findingsError = undefined;
  listedDevices = [{ id: "dev-1" }, { id: "dev-2" }];
  complianceError = undefined;
  complianceCalls = [];
  logged = spyOn(console, "error").mockImplementation(() => undefined);
});

afterEach(() => {
  logged.mockRestore();
});

describe("prefetchDevicePage", () => {
  test("stores the Mac, its commands, its profiles and its findings under the client keys", async () => {
    const queryClient = new QueryClient();

    await prefetchDevicePage(queryClient, ORG, DEVICE_ID, COMMAND_QUERY);

    expect(profileCalls).toEqual([[ORG, DEVICE_ID]]);
    expect(queryClient.getQueryData(DEVICE_KEYS.profiles(ORG, DEVICE_ID))).toEqual({
      success: true,
      data: PROFILES,
    });
    expect(queryClient.getQueryData(DEVICE_KEYS.detail(ORG, DEVICE_ID))).toEqual({
      success: true,
      data: DEVICE,
    });
    expect(queryClient.getQueryData(DEVICE_KEYS.commands(ORG, DEVICE_ID, COMMAND_QUERY))).toEqual({
      success: true,
      data: COMMANDS,
    });
    expect(queryClient.getQueryData(DEVICE_KEYS.findings(ORG, DEVICE_ID))).toEqual({
      success: true,
      data: FINDINGS,
    });
    expect(logged).not.toHaveBeenCalled();
  });

  test("logs a failed profile request and leaves it to the client", async () => {
    profilesError = new Error("boom");
    const queryClient = new QueryClient();

    await prefetchDevicePage(queryClient, ORG, DEVICE_ID, COMMAND_QUERY);

    expect(queryClient.getQueryData(DEVICE_KEYS.profiles(ORG, DEVICE_ID))).toBeUndefined();
    expect(queryClient.getQueryData(DEVICE_KEYS.detail(ORG, DEVICE_ID))).toBeDefined();
    expect(logged).toHaveBeenCalledWith(
      "[device-page] profiles prefetch failed, client will refetch:",
      profilesError
    );
  });

  test("logs a failed findings request and leaves it to the client", async () => {
    findingsError = new Error("boom");
    const queryClient = new QueryClient();

    await prefetchDevicePage(queryClient, ORG, DEVICE_ID, COMMAND_QUERY);

    expect(queryClient.getQueryData(DEVICE_KEYS.findings(ORG, DEVICE_ID))).toBeUndefined();
    expect(queryClient.getQueryData(DEVICE_KEYS.profiles(ORG, DEVICE_ID))).toBeDefined();
    expect(logged).toHaveBeenCalledWith(
      "[device-page] findings prefetch failed, client will refetch:",
      findingsError
    );
  });
});

describe("prefetchDevices", () => {
  test("stores the page and the compliance of its Macs under the client keys", async () => {
    const queryClient = new QueryClient();

    await prefetchDevices(queryClient, ORG, DEVICE_QUERY);

    expect(queryClient.getQueryData(DEVICE_KEYS.list(ORG, DEVICE_QUERY))).toEqual({
      success: true,
      data: listedDevices,
    });
    expect(complianceCalls).toEqual([[ORG, ["dev-1", "dev-2"]]]);
    expect(queryClient.getQueryData(DEVICE_KEYS.compliance(ORG, ["dev-1", "dev-2"]))).toEqual({
      success: true,
      data: COMPLIANCE,
    });
    expect(logged).not.toHaveBeenCalled();
  });

  test("asks for no compliance when the page has no Macs", async () => {
    listedDevices = [];
    const queryClient = new QueryClient();

    await prefetchDevices(queryClient, ORG, DEVICE_QUERY);

    expect(complianceCalls).toEqual([]);
    expect(queryClient.getQueryData(DEVICE_KEYS.list(ORG, DEVICE_QUERY))).toBeDefined();
  });

  test("logs a failed compliance request and keeps the page", async () => {
    complianceError = new Error("boom");
    const queryClient = new QueryClient();

    await prefetchDevices(queryClient, ORG, DEVICE_QUERY);

    expect(
      queryClient.getQueryData(DEVICE_KEYS.compliance(ORG, ["dev-1", "dev-2"]))
    ).toBeUndefined();
    expect(queryClient.getQueryData(DEVICE_KEYS.list(ORG, DEVICE_QUERY))).toBeDefined();
    expect(logged).toHaveBeenCalledWith(
      "[devices-page] compliance prefetch failed, client will refetch:",
      complianceError
    );
  });
});
