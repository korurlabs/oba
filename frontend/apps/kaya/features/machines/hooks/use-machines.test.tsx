import { afterAll, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";

import { hasRole, type OrganizationRole } from "@/lib/identity/schemas";

// The query and the viewer are replaced: useQuery hands back the options it
// was given, so the test reads whether the agent list would be fetched.
let role: OrganizationRole = "MEMBER";

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualQuery = { ...(await import("@tanstack/react-query")) };
const actualIdentity = { ...(await import("@/lib/identity/identity-context")) };
mock.module("@tanstack/react-query", () => ({
  ...actualQuery,
  useQuery: (options: unknown) => options,
}));
mock.module("@/lib/identity/identity-context", () => ({
  ...actualIdentity,
  useIdentity: () => ({
    me: { id: "user-me" },
    organization: { organizationId: "org-1", name: "Acme", role },
    switchOrganization: () => undefined,
    can: (required: OrganizationRole) => hasRole(role, required),
  }),
}));
afterAll(() => {
  mock.module("@tanstack/react-query", () => actualQuery);
  mock.module("@/lib/identity/identity-context", () => actualIdentity);
});

const { useAgents } = await import("./use-machines");

type AgentQueryOptions = { queryKey: unknown[]; enabled: boolean };

/** Hands the agent query's options to the test. */
function AgentQueryProbe({
  enabled,
  onOptions,
}: {
  enabled?: boolean;
  onOptions: (options: AgentQueryOptions) => void;
}) {
  onOptions(useAgents({ enabled }) as unknown as AgentQueryOptions);
  return null;
}

function agentQueryOf(viewer: OrganizationRole, enabled?: boolean): AgentQueryOptions {
  role = viewer;
  const seen: AgentQueryOptions[] = [];
  renderToStaticMarkup(
    <AgentQueryProbe
      enabled={enabled}
      onOptions={(options: AgentQueryOptions) => void seen.push(options)}
    />
  );
  const [options] = seen;
  if (options === undefined) throw new Error("The probe rendered no agent query");
  return options;
}

describe("useAgents", () => {
  test.each(["OWNER", "ADMIN"] as const)("fetches the agents for an %s", (viewer) => {
    expect(agentQueryOf(viewer).enabled).toBe(true);
  });

  test("never asks for them as a MEMBER, whom the platform refuses", () => {
    expect(agentQueryOf("MEMBER").enabled).toBe(false);
    expect(agentQueryOf("MEMBER", true).enabled).toBe(false);
  });

  test("holds the read while its caller does not need them", () => {
    expect(agentQueryOf("OWNER", false).enabled).toBe(false);
    expect(agentQueryOf("ADMIN", true).enabled).toBe(true);
  });

  test("keeps them under the organization's machines, so a machine change reloads them", () => {
    expect(agentQueryOf("ADMIN").queryKey).toEqual(["machines", "org-1", "agents"]);
  });
});
