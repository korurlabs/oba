import { afterAll, afterEach, beforeEach, expect, mock, test } from "bun:test";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";

let accountOrganization: string | null;
let sessionOrganization: string | null;
let updates: unknown[];

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualReact = { ...(await import("next-auth/react")) };
const actualGetMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
mock.module("next-auth/react", () => ({
  ...actualReact,
  useSession: () => ({
    status: "authenticated",
    data: { user: { defaultOrganizationId: sessionOrganization } },
    update: async (data: unknown) => {
      updates.push(data);
    },
  }),
}));
mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualGetMe,
  useGetMe: () => ({
    data: { data: { defaultOrganizationId: accountOrganization } },
    refetch: async () => undefined,
  }),
}));
afterAll(() => {
  mock.module("next-auth/react", () => actualReact);
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualGetMe);
});

const { useAccountOrganizationSync } = await import("./use-account-organization-sync");

function Probe() {
  useAccountOrganizationSync();
  return null;
}

beforeEach(() => {
  updates = [];
});
afterEach(cleanup);

test("a switch made in another app refreshes Mail's session, once", async () => {
  accountOrganization = "org-2";
  sessionOrganization = "org-1";
  await renderLive(<Probe />);
  // With an argument, because a bare update() would return the session unchanged.
  expect(updates).toEqual([{}]);
});

test("the same organization on both sides refreshes nothing", async () => {
  accountOrganization = "org-1";
  sessionOrganization = "org-1";
  await renderLive(<Probe />);
  expect(updates).toEqual([]);
});
