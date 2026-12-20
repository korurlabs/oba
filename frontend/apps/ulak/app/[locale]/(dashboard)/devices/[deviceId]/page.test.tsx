import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { QueryClient } from "@tanstack/react-query";
import type { ReactElement } from "react";
import type { DeviceCommandQueryRequest } from "@/features/devices/schemas";

// The page prefetches the organization and the Mac with the URL's page of
// commands. Both prefetches and the session are recorders; the page, the URL
// parsing and the boundary are real.
let organizationId: string | undefined;
let sections: string[];
let prefetched: Array<{
  organizationId: string;
  deviceId: string;
  query: DeviceCommandQueryRequest;
}>;

const actualPrefetch = { ...(await import("../../_lib/prefetch-current-organization")) };
const actualDevicePrefetch = { ...(await import("@/features/devices/lib/prefetch")) };
const actualAuth = { ...(await import("@oba/shared/libs/auth")) };
const actualServerIntl = { ...(await import("next-intl/server")) };

mock.module("../../_lib/prefetch-current-organization", () => ({
  ...actualPrefetch,
  prefetchCurrentOrganization: async (_queryClient: QueryClient, section: string) => {
    sections.push(section);
  },
}));
mock.module("@/features/devices/lib/prefetch", () => ({
  ...actualDevicePrefetch,
  prefetchDevicePage: async (
    _queryClient: QueryClient,
    prefetchedOrganizationId: string,
    deviceId: string,
    query: DeviceCommandQueryRequest
  ) => {
    prefetched.push({ organizationId: prefetchedOrganizationId, deviceId, query });
  },
}));
mock.module("@oba/shared/libs/auth", () => ({
  ...actualAuth,
  auth: async () => (organizationId ? { user: { defaultOrganizationId: organizationId } } : null),
}));
mock.module("next-intl/server", () => ({
  ...actualServerIntl,
  getTranslations: async () => (key: string) => key,
}));

afterAll(() => {
  mock.module("../../_lib/prefetch-current-organization", () => actualPrefetch);
  mock.module("@/features/devices/lib/prefetch", () => actualDevicePrefetch);
  mock.module("@oba/shared/libs/auth", () => actualAuth);
  mock.module("next-intl/server", () => actualServerIntl);
});

const { default: DevicePage, generateMetadata } = await import("./page");

type PageElement = ReactElement<{
  children: ReactElement<{ section: string; deviceId: string }>;
}>;

beforeEach(() => {
  organizationId = "org-1";
  sections = [];
  prefetched = [];
});

describe("device page", () => {
  test("prefetches the Mac and the URL's page of commands around the device section", async () => {
    const element = (await DevicePage({
      params: Promise.resolve({ deviceId: "dev-1" }),
      searchParams: Promise.resolve({ page: "2", sortBy: "status" }),
    })) as PageElement;

    expect(sections).toEqual(["device"]);
    expect(prefetched).toEqual([
      {
        organizationId: "org-1",
        deviceId: "dev-1",
        query: { page: 2, amount: 20, sortBy: "status", sortDirection: "desc" },
      },
    ]);
    expect(element.props.children.props).toMatchObject({ section: "device", deviceId: "dev-1" });
  });

  test("prefetches no device without a default organization", async () => {
    organizationId = undefined;

    await DevicePage({
      params: Promise.resolve({ deviceId: "dev-1" }),
      searchParams: Promise.resolve({}),
    });

    expect(prefetched).toEqual([]);
    expect(sections).toEqual(["device"]);
  });

  test("is titled as a device", async () => {
    expect(await generateMetadata()).toEqual({ title: "title" });
  });
});
