import { afterAll, afterEach, describe, expect, mock, test } from "bun:test";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import { cleanup, renderLive } from "@oba/shared/testing/live-render";

// useOrganizationPacksForPicker runs for real on a live query client; only the API and the identity are fixed.
let listCalls = 0;
let answer: () => Promise<unknown>;

const actualApi = { ...(await import("@/features/scope/api")) };
const actualIdentity = { ...(await import("@/lib/identity/identity-context")) };
mock.module("@/features/scope/api", () => ({
  ...actualApi,
  listPacks: () => {
    listCalls += 1;
    return answer();
  },
}));
mock.module("@/lib/identity/identity-context", () => ({
  ...actualIdentity,
  useIdentity: () => ({ organization: { organizationId: "org-1" } }),
}));
afterAll(() => {
  mock.module("@/features/scope/api", () => actualApi);
  mock.module("@/lib/identity/identity-context", () => actualIdentity);
});

const { useOrganizationPacksForPicker } = await import("./use-repository-packs");

function Probe({ enabled }: { enabled: boolean }) {
  const packs = useOrganizationPacksForPicker(enabled);
  const names = (packs.data?.data ?? []).map((pack: { name: string }) => pack.name).join(",");
  return <p>{`names:${names} error:${packs.error === null ? "none" : "failed"}`}</p>;
}

const tree = (client: QueryClient, enabled: boolean) => (
  <QueryClientProvider client={client}>
    <Probe enabled={enabled} />
  </QueryClientProvider>
);
const newClient = () => new QueryClient({ defaultOptions: { queries: { retry: false } } });

afterEach(async () => {
  listCalls = 0;
  await cleanup();
});

describe("useOrganizationPacksForPicker", () => {
  test("reads the organization's packs when enabled and caches them under the packs key", async () => {
    answer = async () => ({ data: [{ id: "p-1", name: "korur" }] });
    const client = newClient();
    const screen = await renderLive(tree(client, true));
    await screen.settle();
    expect(screen.text()).toContain("names:korur error:none");
    expect(listCalls).toBe(1);
    expect(
      client
        .getQueryCache()
        .getAll()
        .map((query) => query.queryKey)
    ).toEqual([["versioned", "org-1", "owners", "packs"]]);
  });

  test("makes no request while disabled", async () => {
    answer = async () => ({ data: [] });
    const screen = await renderLive(tree(newClient(), false));
    await screen.settle();
    expect(listCalls).toBe(0);
    expect(screen.text()).toContain("names: error:none");
  });

  test("reports a failed read as an error", async () => {
    answer = async () => {
      throw new Error("boom");
    };
    const screen = await renderLive(tree(newClient(), true));
    await screen.settle();
    expect(screen.text()).toContain("error:failed");
  });
});
