import { describe, expect, test } from "bun:test";
import { createTranslator, NextIntlClientProvider, type Messages } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";

import {
  AccountLink,
  accountSessionsHref,
  agentRunsHref,
  MachineLink,
  PackLink,
  packsPageHref,
  personSessionsHref,
  RepositoryLink,
  SessionLink,
  sessionHref,
  sessionLabel,
  UserLink,
} from "./entity-links";

const messages = { ...sharedMessages, ...appMessages };
const appOnly: Messages = appMessages;
const t = createTranslator({ locale: "en", messages: appOnly, namespace: "entityLinks" });
const tTime = createTranslator({ locale: "en", messages: appOnly, namespace: "time" });

const USER_ID = "9f8e7d6c-0000-4000-8000-000000000003";

function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

describe("entity hrefs", () => {
  /** The user links open the filters the wall and the runs list read from the URL. */
  test("point at the wall and runs filters and encode the id", () => {
    expect(personSessionsHref("user-1")).toBe("/?userId=user-1");
    expect(agentRunsHref("agent-1")).toBe("/runs?agentUserId=agent-1");
    expect(packsPageHref("pack-1")).toBe("/packs?pack=pack-1");
    expect(sessionHref("a/b c")).toBe("/sessions/a%2Fb%20c");
    expect(accountSessionsHref("acc 1")).toBe("/?accountId=acc%201");
  });
});

describe("UserLink", () => {
  /** A person opens the wall filtered on them, an agent its runs, each named with where it goes. */
  test("links a person to their sessions and an agent to its runs", () => {
    const person = markup(<UserLink userId="user-1" name="Ada" />);
    expect(person).toContain('href="/?userId=user-1"');
    expect(person).toContain('title="Sessions of Ada"');
    expect(person).toContain(">Ada</a>");

    const agent = markup(<UserLink userId="agent-1" name="Builder Bot" agent />);
    expect(agent).toContain('href="/runs?agentUserId=agent-1"');
    expect(agent).toContain('title="Runs of Builder Bot"');
  });

  /** A user without a name reads "Unknown user", never the id. */
  test("names a user without a name as unknown, never by id", () => {
    const html = markup(<UserLink userId={USER_ID} name={null} />);
    expect(html).toContain(">Unknown user</a>");
    expect(html).not.toContain(">9f8e7d6c");
  });

  /** Without an id there is nowhere to go, so the name is plain text. */
  test("shows plain text without an id", () => {
    const html = markup(<UserLink userId={null} name="Ada" />);
    expect(html).toBe("<span>Ada</span>");
  });
});

describe("page links", () => {
  /** Each reference links to its own page by name. */
  test("link repositories, accounts, machines and packs to their pages", () => {
    expect(markup(<RepositoryLink repositoryId="repo-1" name="api" />)).toBe(
      '<a class="hover:underline" href="/repositories/repo-1">api</a>'
    );
    expect(markup(<AccountLink accountId="acc-1" label="ada@example.com" />)).toContain(
      'href="/accounts/acc-1"'
    );
    expect(markup(<MachineLink machineId="m-1" name="laptop" />)).toContain('href="/machines/m-1"');
    expect(markup(<PackLink packId="pack-1" name="Backend" />)).toContain(
      'href="/packs?pack=pack-1"'
    );
  });

  /** A missing id gives plain text, and a missing name its fallback word. */
  test("show plain text without an id and a fallback word without a name", () => {
    expect(markup(<RepositoryLink repositoryId={null} name="api" />)).toBe("<span>api</span>");
    expect(markup(<MachineLink machineId=" " name={null} />)).toBe("<span>Unknown machine</span>");
    expect(markup(<AccountLink accountId={undefined} label="" />)).toBe(
      "<span>Unknown account</span>"
    );
    expect(markup(<PackLink packId={null} name={null} />)).toBe("<span>Unknown pack</span>");
    expect(markup(<RepositoryLink repositoryId="repo-1" name={null} />)).toContain(
      ">Unknown repository</a>"
    );
  });
});

describe("SessionLink", () => {
  /** A session reads as its title, else the moment it started, never as its id. */
  test("labels a session by title, else by its start, never by id", () => {
    expect(sessionLabel(t, tTime, { title: "Fix the login", startedAt: null })).toBe(
      "Fix the login"
    );
    const dated = sessionLabel(t, tTime, { title: " ", startedAt: "2026-10-23T11:30:00Z" });
    expect(dated).toStartWith("Session of ");
    expect(dated).toContain("2026");
    expect(sessionLabel(t, tTime, { title: null, startedAt: null })).toBe("Untitled session");
  });

  test("links to the session page with the label as its hover title", () => {
    const html = markup(
      <SessionLink sessionId="c0ffee00-1111" title={null} startedAt="2026-10-23T11:30:00Z" />
    );
    expect(html).toContain('href="/sessions/c0ffee00-1111"');
    expect(html).toContain(">Session of ");
    expect(html).not.toContain(">c0ffee00");
    expect(markup(<SessionLink sessionId={null} title="Plan" startedAt={null} />)).toBe(
      '<span title="Plan">Plan</span>'
    );
  });
});
