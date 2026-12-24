import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";

import type { AccountListResponse } from "../schemas";
import { AccountUsers, MachineCount, OrganizationValue } from "./accounts-page";

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider
      locale="en"
      messages={{ ...sharedMessages, ...appMessages }}
      timeZone="UTC"
    >
      {node}
    </NextIntlClientProvider>
  );
}

function account(overrides: Partial<AccountListResponse> = {}): AccountListResponse {
  return {
    id: "acc-1",
    provider: "CLAUDE",
    accountEmail: "ada@example.com",
    users: [],
    machines: 2,
    activeMachines: 2,
    usage: { state: "NO_SNAPSHOT", sharedWith: [] },
    ...overrides,
  };
}

describe("the accounts list cells", () => {
  /** Each user opens their sessions, the reference an admin follows from an account. */
  test("links every user to their sessions", () => {
    const html = markup(
      <AccountUsers
        users={[
          { userId: "u-1", displayName: "Ada", source: "RECORDER" },
          { userId: "u-2", displayName: "Bob", source: "RECORDER" },
        ]}
      />
    );
    expect(html).toContain('href="/?userId=u-1"');
    expect(html).toContain('href="/?userId=u-2"');
  });

  /** An agent on the account opens its runs, as everywhere else an agent is named. */
  test("links an agent to its runs and a person to their sessions", () => {
    const html = markup(
      <AccountUsers
        users={[
          { userId: "u-1", displayName: "Ada", userKind: "HUMAN", source: "RECORDER" },
          { userId: "a-1", displayName: "Builder", userKind: "AGENT", source: "RECORDER" },
        ]}
      />
    );
    expect(html).toContain('href="/?userId=u-1"');
    expect(html).toContain('href="/runs?agentUserId=a-1"');
  });

  /** "2 / 3" read as "2 of 3 allowed"; the count now says which machines are retired. */
  test("counts active machines and names the retired ones apart", () => {
    expect(markup(<MachineCount account={account()} />)).toContain("2 active");
    const html = markup(<MachineCount account={account({ machines: 3, activeMachines: 2 })} />);
    expect(html).toContain("+1 retired");
    expect(html).toContain('href="/accounts/acc-1#machines"');
  });

  /** A personal plan is a badge with the reason on hover; an organization is its name. */
  test("marks a personal account and names an organization", () => {
    const personal = markup(<OrganizationValue account={{}} />);
    expect(personal).toContain("Personal");
    expect(personal).toContain('title="Paid by the person, not by the company."');
    expect(
      markup(
        <OrganizationValue
          account={{ accountOrganizationUuid: "o", accountOrganizationName: "Korur" }}
        />
      )
    ).toBe("Korur");
  });
});
