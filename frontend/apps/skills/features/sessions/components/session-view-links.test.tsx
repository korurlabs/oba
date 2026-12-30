import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";

import type { SessionDetailResponse } from "../schemas";

// The session page reads the session through its detail hook and its panels
// through the query cache, under a session and a router; those are replaced
// with a loaded session without events, and the rendering is real.
let detail: SessionDetailResponse;

const actualQuery = { ...(await import("@tanstack/react-query")) };
const actualIdentity = { ...(await import("@/lib/identity/identity-context")) };
const actualNavigation = { ...(await import("next/navigation")) };
const actualDetail = { ...(await import("../hooks/use-session-detail")) };

const idle = { isPending: false, mutate: () => undefined, mutateAsync: async () => ({}) };
const refetch = async () => undefined;

mock.module("@tanstack/react-query", () => ({
  ...actualQuery,
  useQuery: () => ({ data: undefined, error: null, refetch }),
  useMutation: () => idle,
  useMutationState: () => [],
  useQueryClient: () => ({}),
}));
mock.module("@/lib/identity/identity-context", () => ({
  ...actualIdentity,
  useIdentity: () => ({
    me: { id: "user-me" },
    organization: { organizationId: "org-1", name: "Korur", role: "MEMBER" },
    switchOrganization: () => undefined,
    can: () => false,
  }),
}));
mock.module("next/navigation", () => ({
  ...actualNavigation,
  useRouter: () => ({ push: () => undefined, replace: () => undefined }),
}));
mock.module("../hooks/use-session-detail", () => ({
  ...actualDetail,
  useSessionDetail: () => ({
    detail: { data: { data: detail }, error: null, refetch },
    events: { data: { data: [] }, error: null, refetch },
    handoffs: { data: { data: [] }, error: null, refetch },
    deleted: false,
  }),
}));

afterAll(() => {
  mock.module("@tanstack/react-query", () => actualQuery);
  mock.module("@/lib/identity/identity-context", () => actualIdentity);
  mock.module("next/navigation", () => actualNavigation);
  mock.module("../hooks/use-session-detail", () => actualDetail);
});

const { SessionView } = await import("./session-view");

const DETAIL: SessionDetailResponse = {
  id: "c1",
  sessionId: "s1",
  title: "Fix the tests",
  userId: "user-bob",
  userDisplayName: "Bob",
  ended: true,
  eventCount: 0,
  features: [],
  links: [],
  subagents: [],
  skillUses: [],
  handoffs: [],
  createdAt: "2026-12-01T11:58:00Z",
};

function render(session: SessionDetailResponse): string {
  detail = session;
  return renderToStaticMarkup(
    <NextIntlClientProvider
      locale="en"
      messages={{ ...sharedMessages, ...appMessages }}
      timeZone="UTC"
    >
      <SessionView sessionId="s1" />
    </NextIntlClientProvider>
  );
}

describe("SessionView links", () => {
  test("the session's user links to their runs as an agent and their sessions as a person", () => {
    expect(render({ ...DETAIL, userKind: "AGENT" })).toContain('href="/runs?agentUserId=user-bob"');
    expect(render({ ...DETAIL, userKind: "HUMAN" })).toContain('href="/?userId=user-bob"');
  });

  test("the Claude account fact links to the account, and reads unknown without one", () => {
    const linked = render({ ...DETAIL, accountId: "acc-1", accountEmail: "bob@korur.com" });
    expect(linked).toContain('href="/accounts/acc-1"');
    expect(linked).toContain(">bob@korur.com</a>");
    expect(render(DETAIL)).not.toContain("/accounts/");
  });

  /** The member the git email belongs to is a link, to the agent's runs when an agent. */
  test("the identity warning links the member the git email belongs to", () => {
    const html = render({
      ...DETAIL,
      gitAuthorEmail: "builder@korur.com",
      identityConflictUserId: "agent-1",
      identityConflictUserDisplayName: "Builder",
      identityConflictUserKind: "AGENT",
    });
    expect(html).toContain("builder@korur.com");
    expect(html).toContain('href="/runs?agentUserId=agent-1"');
  });
});
