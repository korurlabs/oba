import { describe, expect, test } from "bun:test";
import { createTranslator, NextIntlClientProvider, type Messages } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";

import appMessages from "@/locales/en.json";

import type { PlanListResponse } from "../schemas";
import { sessionTitleOf } from "./plan-detail-data";
import { PlanRows } from "./plans-page";

const NOW = Date.parse("2026-12-20T12:00:00Z");

const plan = (fields: Partial<PlanListResponse>): PlanListResponse => ({
  id: "p-1",
  kind: "SESSION",
  title: "Show plans",
  path: null,
  ticketId: null,
  repository: { id: "r-1", name: "oba" },
  pack: null,
  user: { id: "u-ada", name: "Ada" },
  reviewState: "OPEN",
  latestVersionNumber: 2,
  openFeedbackCount: 3,
  lastChangedAt: "2026-12-20T11:55:00Z",
  ...fields,
});

function render(plans: PlanListResponse[]): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={appMessages} timeZone="UTC">
      <PlanRows plans={plans} now={NOW} />
    </NextIntlClientProvider>
  );
}

describe("PlanRows", () => {
  test("links the repository and the author, and shows the age with the exact time", () => {
    const html = render([plan({})]);
    expect(html).toContain('href="/repositories/r-1"');
    expect(html).toContain('href="/?userId=u-ada"');
    expect(html).toContain("5 min ago");
    expect(html).toContain(">3<");
  });

  test("an agent plan's author opens the agent's runs and its feedback count is not shown", () => {
    const html = render([
      plan({ kind: "AGENT", user: { id: "u-bot", name: "Builder" }, openFeedbackCount: 4 }),
    ]);
    expect(html).toContain('href="/runs?agentUserId=u-bot"');
    expect(html).not.toContain(">4<");
    expect(html).toContain(appMessages.plans.list.agentFeedbackHint.replace(/'/g, "&#x27;"));
  });

  test("an agent plan's ticket key opens that ticket's agent runs", () => {
    const html = render([
      plan({ kind: "AGENT", ticketId: "t-1", ticketKey: "KZN-311", ticketBoardId: "b-1" }),
    ]);
    expect(html).toContain('href="/runs/boards/b-1/tickets/t-1"');
    expect(html).toContain(">KZN-311<");
  });

  test("a plan without a ticket key and board shows no ticket", () => {
    const html = render([
      plan({}),
      plan({ id: "p-2", kind: "AGENT", ticketId: "t-1", ticketKey: null, ticketBoardId: null }),
    ]);
    expect(html).not.toContain('href="/runs/boards/');
    expect(html).not.toContain("Ticket removed");
    expect(html).not.toMatch(/null|undefined/);
  });

  test("a plan nobody decided before its session ended reads as not reviewed", () => {
    expect(render([plan({ reviewState: "CLOSED" })])).toContain(">Not reviewed<");
  });
});

describe("sessionTitleOf", () => {
  const messages: Messages = appMessages;
  const t = createTranslator({ locale: "en", messages, namespace: "plans" });
  const latest = { sessionId: "s-9", title: "Fix the login", ended: false, branch: null };

  test("names the latest version's session by its title", () => {
    expect(sessionTitleOf(t, "s-9", latest)).toBe("Fix the login");
    expect(sessionTitleOf(t, "s-9", { ...latest, title: " " })).toBe("the latest session");
  });

  test("names any other session without its id", () => {
    expect(sessionTitleOf(t, "s-1", latest)).toBe("another session");
    expect(sessionTitleOf(t, "s-1", null)).toBe("another session");
  });
});
