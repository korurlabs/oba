import { afterAll, afterEach, beforeEach, describe, expect, mock, spyOn, test } from "bun:test";
import { QueryClient } from "@tanstack/react-query";
import { DEVICE_KEYS } from "../hooks/query-keys";
import type { DeviceCommandQueryRequest } from "../schemas";

// The api calls are stand-ins that answer or fail per test.
let profilesError: unknown;
let profileCalls: string[][];
// The logged failures are read from a stand-in: a test file that loads
// next/server earlier leaves a console.error that needs a request scope.
let logged: ReturnType<typeof spyOn<Console, "error">>;

const DEVICE = { id: "dev-1" };
const COMMANDS = [{ id: "cmd-1" }];
const PROFILES = [{ profileId: "prof-1", state: "CURRENT" }];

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
}));

afterAll(() => {
  mock.module("../api", () => actualApi);
});

const { prefetchDevicePage } = await import("./prefetch");

const ORG = "org-1";
const DEVICE_ID = "dev-1";
const COMMAND_QUERY: DeviceCommandQueryRequest = {
  page: 1,
  amount: 20,
  sortBy: "createdAt",
  sortDirection: "desc",
};

beforeEach(() => {
  profilesError = undefined;
  profileCalls = [];
  logged = spyOn(console, "error").mockImplementation(() => undefined);
});

afterEach(() => {
  logged.mockRestore();
});

describe("prefetchDevicePage", () => {
  test("stores the Mac, its commands and its profiles under the client keys", async () => {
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
});
