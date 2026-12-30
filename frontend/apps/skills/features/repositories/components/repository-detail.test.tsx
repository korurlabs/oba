import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";
import { SkillsApiError } from "@/lib/api/errors";
import { hasRole } from "@/lib/identity/schemas";

import type { RepositoryListResponse } from "../schemas";

// The page reads its repository through the repository hook and each section
// through its own hook; those reads are replaced, the rendering is real.
type Read = { data: { data: unknown } | undefined; error: unknown };

let repository: Read = { data: undefined, error: null };
let sessions: Read = { data: undefined, error: null };
let plans: Read = { data: undefined, error: null };
let lessons: Read = { data: undefined, error: null };
const loading: Read = { data: undefined, error: null };
const asked: string[] = [];

const withRefetch = (read: Read) => ({ ...read, refetch: async () => undefined });

const REPOSITORY: RepositoryListResponse = {
  id: "r-1",
  name: "village",
  remoteUrl: "git@github.com:acme/village.git",
  ticketUrlTemplate: null,
  status: "ACTIVE",
  createdAt: "2026-10-20T08:00:00Z",
};

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actual = {
  identity: { ...(await import("@/lib/identity/identity-context")) },
  repositories: { ...(await import("../hooks/use-repositories")) },
  packs: { ...(await import("../hooks/use-repository-packs")) },
  releases: { ...(await import("@/features/releases/hooks/use-releases")) },
  sessions: { ...(await import("@/features/sessions/hooks/use-sessions")) },
  plans: { ...(await import("@/features/plans/hooks/use-plans")) },
  lessons: { ...(await import("@/features/lessons/hooks/use-lessons")) },
};

mock.module("@/lib/identity/identity-context", () => ({
  ...actual.identity,
  useIdentity: () => ({
    me: { id: "user-me" },
    organization: { organizationId: "org-1", name: "Korur", role: "MEMBER" },
    switchOrganization: () => undefined,
    can: (required: "OWNER" | "ADMIN" | "MEMBER") => hasRole("MEMBER", required),
  }),
}));
mock.module("../hooks/use-repositories", () => ({
  ...actual.repositories,
  useRepository: (id: string) => {
    asked.push(id);
    return withRefetch(repository);
  },
}));
mock.module("../hooks/use-repository-packs", () => ({
  ...actual.packs,
  useRepositoryPackChoice: () => ({ list: withRefetch(loading) }),
}));
mock.module("@/features/releases/hooks/use-releases", () => ({
  ...actual.releases,
  useReleases: () => withRefetch(loading),
}));
mock.module("@/features/sessions/hooks/use-sessions", () => ({
  ...actual.sessions,
  useSessions: () => withRefetch(sessions),
}));
mock.module("@/features/plans/hooks/use-plans", () => ({
  ...actual.plans,
  usePlans: () => withRefetch(plans),
}));
mock.module("@/features/lessons/hooks/use-lessons", () => ({
  ...actual.lessons,
  useLessons: () => withRefetch(lessons),
}));

afterAll(() => {
  mock.module("@/lib/identity/identity-context", () => actual.identity);
  mock.module("../hooks/use-repositories", () => actual.repositories);
  mock.module("../hooks/use-repository-packs", () => actual.packs);
  mock.module("@/features/releases/hooks/use-releases", () => actual.releases);
  mock.module("@/features/sessions/hooks/use-sessions", () => actual.sessions);
  mock.module("@/features/plans/hooks/use-plans", () => actual.plans);
  mock.module("@/features/lessons/hooks/use-lessons", () => actual.lessons);
});

const { RepositoryDetail } = await import("./repository-detail");

const detail = appMessages.repositories.detail;

function render(): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider
      locale="en"
      messages={{ ...sharedMessages, ...appMessages }}
      timeZone="UTC"
    >
      <RepositoryDetail repositoryId="r-1" />
    </NextIntlClientProvider>
  );
}

describe("RepositoryDetail", () => {
  test("reads the repository by its own id and shows it", () => {
    asked.length = 0;
    repository = { data: { data: REPOSITORY }, error: null };
    const html = render();
    expect(asked).toContain("r-1");
    expect(html).toContain(">village<");
    expect(html).toContain("git@github.com:acme/village.git");
  });

  test("an unknown or foreign id shows the not-found state", () => {
    repository = {
      data: undefined,
      error: new SkillsApiError("Not found", 404, "SKL_NF_001", { repositoryId: "r-1" }),
    };
    const html = render();
    expect(html).toContain(detail.notFoundTitle);
    expect(html).not.toContain(detail.loadFailed);
  });

  test("another failure shows the load error, not the not-found state", () => {
    repository = { data: undefined, error: new SkillsApiError("Boom", 500, null) };
    const html = render();
    expect(html).toContain(detail.loadFailed);
    expect(html).not.toContain(detail.notFoundTitle);
  });

  test("a repository still loading shows the loading state", () => {
    repository = { data: undefined, error: null };
    const html = render();
    expect(html).toContain(detail.loading);
  });

  /**
   * A session's, plan's or lesson's agent opens its runs and a person their
   * sessions, by the kind the API names.
   */
  test("links an agent to its runs and a person to their sessions", () => {
    repository = { data: { data: REPOSITORY }, error: null };
    sessions = {
      data: {
        data: [
          {
            id: "row-1",
            sessionId: "s-1",
            title: "Fix tests",
            userId: "agent-1",
            userDisplayName: "Builder",
            userKind: "AGENT",
            ended: false,
            eventCount: 1,
            features: [],
            links: [],
            createdAt: "2026-10-23T09:00:00Z",
          },
        ],
      },
      error: null,
    };
    plans = {
      data: {
        data: [
          {
            id: "p-1",
            kind: "SESSION",
            title: "Show plans",
            repository: { id: "r-1", name: "village" },
            user: { id: "user-ada", name: "Ada", userKind: "HUMAN" },
            reviewState: "OPEN",
            latestVersionNumber: 1,
            openFeedbackCount: 0,
            lastChangedAt: "2026-10-25T10:00:00Z",
          },
        ],
      },
      error: null,
    };
    lessons = {
      data: {
        data: [
          {
            id: "l-1",
            title: "Run Flyway first",
            body: "",
            user: { id: "agent-2", name: "Reviewer", userKind: "AGENT" },
            createdAt: "2026-10-25T09:00:00Z",
            updatedAt: "2026-10-25T09:00:00Z",
            canEdit: false,
            status: "APPROVED",
            recurrences: 0,
            canDecide: false,
          },
        ],
      },
      error: null,
    };
    const html = render();
    expect(html).toContain('href="/runs?agentUserId=agent-1"');
    expect(html).toContain('href="/?userId=user-ada"');
    expect(html).toContain('href="/runs?agentUserId=agent-2"');
    sessions = loading;
    plans = loading;
    lessons = loading;
  });
});
