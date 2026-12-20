import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { QueryClient } from "@tanstack/react-query";
import type { ReactElement } from "react";
import type { DeviceQueryRequest } from "@/features/devices/schemas";

// The page prefetches the organization through the shared section prefetch and
// the page of devices the URL asks for. Both prefetches and the session are
// recorders; the page, its metadata, the filter parsing and the boundary are real.
let organizationId: string | undefined;
let sections: string[];
let deviceQueries: Array<{ organizationId: string; query: DeviceQueryRequest }>;

const actualPrefetch = { ...(await import("../_lib/prefetch-current-organization")) };
const actualDevicePrefetch = { ...(await import("@/features/devices/lib/prefetch")) };
const actualAuth = { ...(await import("@oba/shared/libs/auth")) };
const actualServerIntl = { ...(await import("next-intl/server")) };

mock.module("../_lib/prefetch-current-organization", () => ({
  ...actualPrefetch,
  prefetchCurrentOrganization: async (_queryClient: QueryClient, section: string) => {
    sections.push(section);
  },
}));
mock.module("@/features/devices/lib/prefetch", () => ({
  ...actualDevicePrefetch,
  prefetchDevices: async (
    queryClient: QueryClient,
    prefetchedOrganizationId: string,
    query: DeviceQueryRequest
  ) => {
    deviceQueries.push({ organizationId: prefetchedOrganizationId, query });
    queryClient.setQueryData(["devices", prefetchedOrganizationId], { data: [] });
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
  mock.module("../_lib/prefetch-current-organization", () => actualPrefetch);
  mock.module("@/features/devices/lib/prefetch", () => actualDevicePrefetch);
  mock.module("@oba/shared/libs/auth", () => actualAuth);
  mock.module("next-intl/server", () => actualServerIntl);
});

const { default: DevicesPage, generateMetadata } = await import("./page");

type Dehydrated = { queries: Array<{ queryKey: unknown[] }> };
type PageElement = ReactElement<{ state: Dehydrated; children: ReactElement<{ section: string }> }>;

beforeEach(() => {
  organizationId = "org-1";
  sections = [];
  deviceQueries = [];
});

describe("devices page", () => {
  test("prefetches the organization and the URL's page of devices around the devices section", async () => {
    const element = (await DevicesPage({
      searchParams: Promise.resolve({ status: "ENROLLED", page: "2", sortBy: "model" }),
    })) as PageElement;

    expect(sections).toEqual(["devices"]);
    expect(deviceQueries).toEqual([
      {
        organizationId: "org-1",
        query: { page: 2, amount: 25, sortBy: "model", sortDirection: "asc", status: "ENROLLED" },
      },
    ]);
    expect(element.props.state.queries.map((query) => query.queryKey)).toEqual([
      ["devices", "org-1"],
    ]);
    expect(element.props.children.props.section).toBe("devices");
  });

  test("prefetches no devices without a default organization", async () => {
    organizationId = undefined;

    await DevicesPage({ searchParams: Promise.resolve({}) });

    expect(deviceQueries).toEqual([]);
    expect(sections).toEqual(["devices"]);
  });

  test("is titled with its menu label", async () => {
    expect(await generateMetadata()).toEqual({ title: "devices" });
  });
});
