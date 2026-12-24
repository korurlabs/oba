import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";

import type { AccountDetailResponse } from "../schemas";

// The page reads the account and its machines through their hooks; those are
// replaced with a loaded account and loading machines, the rendering is real.
let account: AccountDetailResponse;

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualAccounts = { ...(await import("../hooks/use-accounts")) };
const actualMachines = { ...(await import("@/features/machines/hooks/use-machines")) };
const refetch = async () => undefined;

mock.module("../hooks/use-accounts", () => ({
  ...actualAccounts,
  useAccount: () => ({ data: { data: account }, error: null, refetch }),
}));
mock.module("@/features/machines/hooks/use-machines", () => ({
  ...actualMachines,
  useMachines: () => ({ data: undefined, error: null, refetch }),
}));
afterAll(() => {
  mock.module("../hooks/use-accounts", () => actualAccounts);
  mock.module("@/features/machines/hooks/use-machines", () => actualMachines);
});

const { AccountDetail } = await import("./account-detail");

const ACCOUNT: AccountDetailResponse = {
  id: "acc-1",
  provider: "CLAUDE",
  accountEmail: "ada@korur.com",
  users: [
    { userId: "user-ada", displayName: "Ada", userKind: "HUMAN", source: "RECORDER" },
    { userId: "agent-1", displayName: "Builder", userKind: "AGENT", source: "RECORDER" },
  ],
  machines: 2,
  activeMachines: 2,
  usage: { state: "NO_SNAPSHOT", sharedWith: [] },
  createdAt: "2026-10-20T08:00:00Z",
};

function render(value: AccountDetailResponse): string {
  account = value;
  return renderToStaticMarkup(
    <NextIntlClientProvider
      locale="en"
      messages={{ ...sharedMessages, ...appMessages }}
      timeZone="UTC"
    >
      <AccountDetail accountId={value.id} />
    </NextIntlClientProvider>
  );
}

describe("AccountDetail", () => {
  /** From an account, its sessions are one click away: the wall filtered by the account. */
  test("the header links to the sessions on this account", () => {
    const html = render(ACCOUNT);
    expect(html).toContain('href="/?accountId=acc-1"');
    expect(html).toContain(appMessages.accounts.detail.sessions);
  });

  test("an agent user links to its runs and a person to their sessions", () => {
    const html = render(ACCOUNT);
    expect(html).toContain('href="/runs?agentUserId=agent-1"');
    expect(html).toContain('href="/?userId=user-ada"');
    expect(html).not.toContain('href="/?userId=agent-1"');
  });
});
