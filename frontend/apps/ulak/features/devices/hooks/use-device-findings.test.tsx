import { afterAll, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import type { ApiResponse } from "@oba/shared/schema";
import type { DeviceCompliance } from "../schemas";
import { DEVICE_KEYS } from "./query-keys";

// React Query is replaced by a recorder that hands the options back, and the
// API client by one that records the request, so the test reads the keys, the
// waits and the single batch request.
type QueryOptions = {
  queryKey: readonly unknown[];
  enabled: boolean;
  queryFn: () => Promise<unknown>;
  select?: (response: ApiResponse<DeviceCompliance[]>) => Map<string, DeviceCompliance>;
};

const requests: { url: string; config: unknown }[] = [];

const actualQuery = { ...(await import("@tanstack/react-query")) };
const actualClient = { ...(await import("@/lib/api/client")) };

mock.module("@tanstack/react-query", () => ({
  ...actualQuery,
  useQuery: (options: unknown) => options,
}));
mock.module("@/lib/api/client", () => ({
  ...actualClient,
  api: {
    get: (url: string, config: unknown) => {
      requests.push({ url, config });
      return Promise.resolve({ data: { success: true, data: [] } });
    },
  },
}));

afterAll(() => {
  mock.module("@tanstack/react-query", () => actualQuery);
  mock.module("@/lib/api/client", () => actualClient);
});

const hooks = await import("./use-device-findings");

function build(hook: () => unknown): QueryOptions {
  let result: unknown;
  function Probe() {
    result = hook();
    return null;
  }
  renderToStaticMarkup(<Probe />);
  return result as QueryOptions;
}

const row = (deviceId: string, openFindingCount: number): DeviceCompliance => ({
  deviceId,
  openFindingCount,
  openFindings: [],
});

describe("useDeviceFindings", () => {
  test("is keyed by the organization and the Mac and waits for the organization", async () => {
    const options = build(() => hooks.useDeviceFindings("org-1", "dev-1"));

    expect(options.queryKey).toEqual(DEVICE_KEYS.findings("org-1", "dev-1"));
    expect(options.enabled).toBe(true);
    expect(build(() => hooks.useDeviceFindings(null, "dev-1")).enabled).toBe(false);

    requests.length = 0;
    await options.queryFn();
    expect(requests[0]?.url).toBe("/devices/dev-1/findings");
  });
});

describe("useDeviceCompliance", () => {
  test("asks once for every Mac of the page, as repeated deviceIds keys", async () => {
    const options = build(() => hooks.useDeviceCompliance("org-1", ["dev-1", "dev-2"]));

    expect(options.queryKey).toEqual(DEVICE_KEYS.compliance("org-1", ["dev-1", "dev-2"]));
    expect(options.enabled).toBe(true);

    requests.length = 0;
    await options.queryFn();
    expect(requests).toEqual([
      {
        url: "/devices/findings",
        config: {
          params: { deviceIds: ["dev-1", "dev-2"] },
          paramsSerializer: { indexes: null },
          headers: { "X-Organization-ID": "org-1" },
        },
      },
    ]);
  });

  test("waits for the organization and for at least one Mac", () => {
    expect(build(() => hooks.useDeviceCompliance(undefined, ["dev-1"])).enabled).toBe(false);
    expect(build(() => hooks.useDeviceCompliance("org-1", [])).enabled).toBe(false);
  });

  test("indexes the answer by device, with a stable selector", () => {
    const options = build(() => hooks.useDeviceCompliance("org-1", ["dev-1", "dev-2"]));
    const byDevice = options.select?.({
      success: true,
      data: [row("dev-2", 3), row("dev-1", 0)],
    } as ApiResponse<DeviceCompliance[]>);

    expect(byDevice?.get("dev-1")?.openFindingCount).toBe(0);
    expect(byDevice?.get("dev-2")?.openFindingCount).toBe(3);
    expect(options.select).toBe(hooks.complianceByDevice);
  });
});
