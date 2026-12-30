import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import type { SessionFilterSubscription } from "../schemas";
import { sessionSkillHref } from "./timeline";
import { IDLE_AFTER_MS, linkText, sessionState, subscriptionOptionLabel } from "./wall-data";

const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "sessions" });
const tPlan = createTranslator({ locale: "en", messages, namespace: "claudePlan" });

const NOW = Date.parse("2026-12-20T12:00:00Z");
const minutesAgo = (minutes: number): string => new Date(NOW - minutes * 60_000).toISOString();

describe("sessionState", () => {
  const session = (lastEventAt: string | null, ended = false) => ({
    ended,
    lastEventAt,
    createdAt: minutesAgo(600),
  });

  test("an ended session reads as ended, even when it also waited", () => {
    expect(sessionState(session(minutesAgo(1), true), NOW, true)).toBe("ended");
  });

  test("a session with recent activity reads as running", () => {
    expect(sessionState(session(minutesAgo(5)), NOW)).toBe("running");
  });

  test("a session silent for the idle time reads as idle, not running", () => {
    expect(sessionState(session(minutesAgo(IDLE_AFTER_MS / 60_000)), NOW)).toBe("idle");
    expect(sessionState(session(minutesAgo(3 * 24 * 60)), NOW)).toBe("idle");
  });

  test("a waiting session stays waiting while silent, since its reply is still owed", () => {
    expect(sessionState(session(minutesAgo(5)), NOW, true)).toBe("waiting");
    expect(sessionState(session(minutesAgo(120)), NOW, true)).toBe("waiting");
  });

  test("a session without events falls back to when it was created", () => {
    expect(sessionState(session(null), NOW)).toBe("idle");
    expect(sessionState({ ended: false, lastEventAt: null, createdAt: minutesAgo(2) }, NOW)).toBe(
      "running"
    );
  });
});

describe("linkText", () => {
  test("a GitHub pull request names its repository and number", () => {
    expect(
      linkText({ kind: "PULL_REQUEST", reference: "https://github.com/korurlabs/oba/pull/12" })
    ).toBe("oba#12");
  });

  test("another pull request reference keeps its last segment", () => {
    expect(linkText({ kind: "PULL_REQUEST", reference: "https://example.com/pr/7" })).toBe("#7");
  });

  test("a ticket reads as its key", () => {
    expect(linkText({ kind: "KAZAN_TICKET", reference: "SKILLS-42" })).toBe("SKILLS-42");
  });
});

describe("subscriptionOptionLabel", () => {
  const subscription = (fields: Partial<SessionFilterSubscription>): SessionFilterSubscription =>
    ({
      uuid: "3f2a9c1e-0000-4000-8000-000000000000",
      name: null,
      seatTier: null,
      billingType: null,
      ...fields,
    }) as SessionFilterSubscription;

  test("shows the organization with its readable plan", () => {
    expect(
      subscriptionOptionLabel(t, tPlan, subscription({ name: "Acme", seatTier: "max_20x" }))
    ).toBe("Acme (Max 20x)");
    expect(
      subscriptionOptionLabel(
        t,
        tPlan,
        subscription({ name: "Acme", billingType: "stripe_subscription" })
      )
    ).toBe(`Acme (${en.claudePlan.billingTypes.stripe_subscription})`);
  });

  test("never shows the organization id", () => {
    const label = subscriptionOptionLabel(t, tPlan, subscription({}));
    expect(label).toBe("Unnamed subscription");
    expect(label).not.toContain("3f2a9c1e");
  });
});

describe("sessionSkillHref", () => {
  test("opens the skill in the session's repository", () => {
    expect(sessionSkillHref("frontend-ui", "r1")).toBe(
      "/skills/.agents%2Fskills%2Ffrontend-ui?scope=repository%3Ar1"
    );
  });

  test("opens the skill alone without a repository", () => {
    expect(sessionSkillHref("frontend-ui", null)).toBe("/skills/.agents%2Fskills%2Ffrontend-ui");
  });
});
