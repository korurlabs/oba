import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import {
  createSessionLinkCreateRequestSchema,
  sessionDetailResponseSchema,
  sessionFiltersResponseSchema,
  sessionHandoffResponseSchema,
  sessionHandoffSummaryResponseSchema,
  sessionListResponseSchema,
  sessionQueryRequestSchema,
  repositoryResponseSchema,
} from ".";

const SESSION = {
  id: "c1",
  sessionId: "s1",
  ended: false,
  eventCount: 12,
  features: ["board-export"],
  links: [],
  createdAt: "2026-10-23T09:00:00Z",
};

describe("sessionListResponseSchema", () => {
  test("reads a session with only its required fields", () => {
    expect(sessionListResponseSchema.safeParse(SESSION).success).toBe(true);
  });

  test("reads the user, machine, account and links of a full session", () => {
    const parsed = sessionListResponseSchema.parse({
      ...SESSION,
      title: "Export",
      repositoryId: "r",
      repositoryName: "village",
      userId: "a",
      userDisplayName: "Ada",
      machineId: "g",
      machineName: "ada-mini",
      identityConflictUserId: "b",
      identityConflictUserDisplayName: "Bob",
      model: "claude-opus",
      accountOrganizationUuid: "uuid",
      lastEventAt: "2026-10-23T09:05:00Z",
      links: [
        {
          id: "l1",
          kind: "PULL_REQUEST",
          reference: "#12",
          url: "https://github.com/senseylabs/x/pull/12",
          source: "RECORDER",
          createdAt: "t",
        },
      ],
    });
    expect(parsed.identityConflictUserId).toBe("b");
    expect(parsed.links[0]?.kind).toBe("PULL_REQUEST");
  });

  /**
   * The user's kind, the conflicting user's kind, the account id and the
   * waiting flag parse; each may be left out, as the API leaves out a null.
   */
  test("reads the user kinds, the account id and whether the session waits", () => {
    const parsed = sessionListResponseSchema.parse({
      ...SESSION,
      userKind: "AGENT",
      identityConflictUserKind: "HUMAN",
      accountId: "acc-1",
      waiting: true,
    });
    expect(parsed.userKind).toBe("AGENT");
    expect(parsed.identityConflictUserKind).toBe("HUMAN");
    expect(parsed.accountId).toBe("acc-1");
    expect(parsed.waiting).toBe(true);
    const bare = sessionListResponseSchema.parse(SESSION);
    expect(bare.userKind).toBeUndefined();
    expect(bare.accountId).toBeUndefined();
    expect(bare.waiting).toBeUndefined();
    expect(sessionListResponseSchema.safeParse({ ...SESSION, userKind: "ROBOT" }).success).toBe(
      false
    );
  });

  /**
   * A session link of kind KAZAN_TICKET with the source AGENT_RUN parses, and keeps that source.
   */
  test("reads the ticket link Skills added for an agent run", () => {
    const parsed = sessionListResponseSchema.parse({
      ...SESSION,
      links: [
        { id: "l", kind: "KAZAN_TICKET", reference: "KAZ-7", source: "AGENT_RUN", createdAt: "t" },
      ],
    });
    expect(parsed.links[0]?.source).toBe("AGENT_RUN");
  });

  test("refuses a link kind the app does not know", () => {
    expect(
      sessionListResponseSchema.safeParse({
        ...SESSION,
        links: [{ id: "l", kind: "SLACK", reference: "x", source: "MANUAL", createdAt: "t" }],
      }).success
    ).toBe(false);
  });
});

describe("sessionFiltersResponseSchema", () => {
  test("reads the choices of every filter", () => {
    expect(
      sessionFiltersResponseSchema.safeParse({
        users: [{ id: "a", displayName: "Ada" }],
        machines: [{ id: "g", machineName: "ada-mini", userId: null }],
        models: ["claude-opus"],
        subscriptions: [{ uuid: "u", name: "Korur", billingType: null }],
      }).success
    ).toBe(true);
    expect(
      sessionFiltersResponseSchema.safeParse({ users: [], machines: [], models: [] }).success
    ).toBe(false);
  });
});

describe("sessionQueryRequestSchema and repositories", () => {
  test("a page holds at most 60 sessions", () => {
    expect(sessionQueryRequestSchema.safeParse({ amount: 60 }).success).toBe(true);
    expect(sessionQueryRequestSchema.safeParse({ amount: 61 }).success).toBe(false);
    expect(sessionQueryRequestSchema.safeParse({ page: 0 }).success).toBe(false);
    expect(sessionQueryRequestSchema.safeParse({ search: "a".repeat(201) }).success).toBe(false);
  });

  test("takes an optional Claude account id", () => {
    expect(sessionQueryRequestSchema.parse({ accountId: "acc-1" }).accountId).toBe("acc-1");
  });

  test("reads a repository", () => {
    expect(
      repositoryResponseSchema.safeParse({
        id: "r",
        name: "n",
        remoteUrl: "u",
        status: "ACTIVE",
      }).success
    ).toBe(true);
    expect(repositoryResponseSchema.safeParse({ id: "r", name: "n" }).success).toBe(false);
  });
});

const DETAIL = {
  ...SESSION,
  ended: true,
  subagents: [],
  skillUses: [],
  handoffs: [],
};

describe("sessionDetailResponseSchema", () => {
  test("reads a detail with its handoffs", () => {
    const parsed = sessionDetailResponseSchema.parse({
      ...DETAIL,
      handoffs: [{ path: "k/a.md", status: "PARTIAL" }],
    });
    expect(parsed.handoffs[0]?.status).toBe("PARTIAL");
  });

  test("reads the user kinds and the account id, null without a conflict or an account", () => {
    const parsed = sessionDetailResponseSchema.parse({
      ...DETAIL,
      userKind: "HUMAN",
      identityConflictUserKind: null,
      accountId: null,
    });
    expect(parsed.userKind).toBe("HUMAN");
    expect(parsed.identityConflictUserKind).toBeNull();
    expect(parsed.accountId).toBeNull();
  });

  test("refuses a detail without its lists", () => {
    const { handoffs: _handoffs, ...rest } = DETAIL;
    void _handoffs;
    expect(sessionDetailResponseSchema.safeParse(rest).success).toBe(false);
  });
});

describe("handoff responses", () => {
  test("a handoff with its content, and a summary whose status is missing", () => {
    expect(
      sessionHandoffResponseSchema.safeParse({ path: "k/a.md", status: "DONE", content: "# x" })
        .success
    ).toBe(true);
    expect(
      sessionHandoffSummaryResponseSchema.safeParse({ path: "k/a.md", status: null }).success
    ).toBe(true);
    expect(sessionHandoffResponseSchema.safeParse({ path: "k/a.md" }).success).toBe(false);
    expect(
      sessionHandoffSummaryResponseSchema.safeParse({ path: "k/a.md", status: "FINISHED" }).success
    ).toBe(false);
  });
});

// The schema as the link form builds it, with the real English refusals.
const messages: Messages = en;
const sessionLinkCreateRequestSchema = createSessionLinkCreateRequestSchema(
  createTranslator({ locale: "en", messages, namespace: "sessions.links.validation" })
);

describe("sessionLinkCreateRequestSchema", () => {
  const link = (kind: string, reference: string) =>
    sessionLinkCreateRequestSchema.safeParse({ kind, reference });

  test("a ticket is a Kazan key, stripped of surrounding whitespace", () => {
    const parsed = sessionLinkCreateRequestSchema.parse({
      kind: "KAZAN_TICKET",
      reference: "  SKILLS-42 ",
    });
    expect(parsed.reference).toBe("SKILLS-42");
    expect(link("KAZAN_TICKET", "skills-42").success).toBe(false);
    expect(link("KAZAN_TICKET", "K-42").success).toBe(false);
    expect(link("KAZAN_TICKET", "SKILLS-42x").success).toBe(false);
  });

  test("a pull request is a GitHub pull request URL", () => {
    expect(link("PULL_REQUEST", "https://github.com/senseylabs/village/pull/7").success).toBe(true);
    expect(link("PULL_REQUEST", "http://github.com/senseylabs/village/pull/7").success).toBe(false);
    expect(link("PULL_REQUEST", "https://github.com/senseylabs/village/issues/7").success).toBe(
      false
    );
    expect(link("PULL_REQUEST", "SKILLS-42").success).toBe(false);
  });

  test("a blank or overlong reference and an unknown kind are refused", () => {
    expect(link("KAZAN_TICKET", "   ").success).toBe(false);
    expect(link("KAZAN_TICKET", `SKILLS-${"1".repeat(500)}`).success).toBe(false);
    expect(link("ISSUE", "SKILLS-42").success).toBe(false);
  });

  test("a refused reference names the expected form", () => {
    const result = link("KAZAN_TICKET", "nope");
    expect(result.success).toBe(false);
    expect(result.error?.issues[0]?.path).toEqual(["reference"]);
    expect(result.error?.issues[0]?.message).toContain("SKILLS-42");
  });
});

describe("sessionDetailResponseSchema, config release", () => {
  test("reads the release, its state and how it was delivered", () => {
    const parsed = sessionDetailResponseSchema.parse({
      ...DETAIL,
      releaseId: "r7",
      releaseNumber: 7,
      releaseState: "STALE",
      deliveredBy: "HOOK",
    });
    expect(parsed.releaseNumber).toBe(7);
    expect(parsed.releaseState).toBe("STALE");
    expect(parsed.deliveredBy).toBe("HOOK");
  });

  test("a session without a reported release reads as null fields", () => {
    const parsed = sessionDetailResponseSchema.parse({
      ...DETAIL,
      releaseId: null,
      releaseNumber: null,
      releaseState: null,
      deliveredBy: null,
    });
    expect(parsed.releaseState).toBeNull();
  });
});
