import { afterAll, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";

import { hasRole, type OrganizationRole } from "@/lib/identity/schemas";

// The query and the viewer are replaced: useQuery hands back the options it was
// given, so the test reads whether, and for which organization, app access would
// be fetched.
let role: OrganizationRole = "MEMBER";
let organizationId = "org-1";

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualQuery = { ...(await import("@tanstack/react-query")) };
const actualIdentity = { ...(await import("@/lib/identity/identity-context")) };
const actualClient = { ...(await import("@/lib/api/client")) };
const calls: string[] = [];
mock.module("@tanstack/react-query", () => ({
  ...actualQuery,
  useQuery: (options: unknown) => options,
}));
mock.module("@/lib/identity/identity-context", () => ({
  ...actualIdentity,
  useIdentity: () => ({
    me: { id: "user-me" },
    organization: { organizationId, name: "Acme", role },
    switchOrganization: () => undefined,
    can: (required: OrganizationRole) => hasRole(role, required),
  }),
}));
mock.module("@/lib/api/client", () => ({
  api: {
    get: async (url: string) => {
      calls.push(url);
      return { data: { success: true, data: [] } };
    },
  },
}));
afterAll(() => {
  mock.module("@tanstack/react-query", () => actualQuery);
  mock.module("@/lib/identity/identity-context", () => actualIdentity);
  mock.module("@/lib/api/client", () => actualClient);
});

const { useAppAccess } = await import("./use-members");

type AppAccessQueryOptions = {
  queryKey: unknown[];
  queryFn: () => Promise<unknown>;
  enabled: boolean;
};

/** The options of the app access query, as a viewer with this role would run it. */
function appAccessQueryOf(viewer: OrganizationRole, organization = "org-1"): AppAccessQueryOptions {
  role = viewer;
  organizationId = organization;
  const seen: AppAccessQueryOptions[] = [];
  function Probe() {
    seen.push(useAppAccess() as unknown as AppAccessQueryOptions);
    return null;
  }
  renderToStaticMarkup(<Probe />);
  const [options] = seen;
  if (options === undefined) throw new Error("The probe rendered no app access query");
  return options;
}

describe("useAppAccess", () => {
  test.each(["OWNER", "ADMIN"] as const)("fetches the app access for an %s", (viewer) => {
    expect(appAccessQueryOf(viewer).enabled).toBe(true);
  });

  test("never asks for it as a MEMBER, whom the platform refuses", () => {
    expect(appAccessQueryOf("MEMBER").enabled).toBe(false);
  });

  test("keeps it under the organization's members", () => {
    expect(appAccessQueryOf("ADMIN").queryKey).toEqual(["members", "org-1", "app-access"]);
  });

  test("reads the organization the viewer has open", async () => {
    const options = appAccessQueryOf("ADMIN", "org-2");
    expect(options.queryKey).toEqual(["members", "org-2", "app-access"]);
    await options.queryFn();
    expect(calls).toEqual(["/organizations/org-2/app-grants/app-access"]);
  });
});
