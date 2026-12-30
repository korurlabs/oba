import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";

// The wall reads its data through hooks, the URL filters and the identity;
// those are replaced with an empty, loaded wall so the texts below the title
// can be compared per role. The rendering is real.
let admin = false;
let search: string | null = null;
const none = { data: { data: [], pagination: null }, error: null, dataUpdatedAt: 1 };

const actualIdentity = { ...(await import("@/lib/identity/identity-context")) };
const actualSessions = { ...(await import("../hooks/use-sessions")) };
const actualParams = { ...(await import("../hooks/use-session-filter-params")) };
const actualAccounts = { ...(await import("@/features/accounts/hooks/use-accounts")) };

mock.module("@/lib/identity/identity-context", () => ({
  ...actualIdentity,
  useIdentity: () => ({
    me: { id: "user-ada" },
    organization: { organizationId: "org-1", name: "Acme", role: "MEMBER" },
    switchOrganization: () => undefined,
    can: () => admin,
  }),
}));
mock.module("../hooks/use-sessions", () => ({
  ...actualSessions,
  useSessions: () => none,
  useSessionFilters: () => ({ data: { data: null }, error: null }),
  useRepositories: () => ({ data: { data: [] }, error: null }),
}));
mock.module("@/features/accounts/hooks/use-accounts", () => ({
  ...actualAccounts,
  useAccountOptions: () => ({ data: { data: [] }, error: null }),
}));
mock.module("../hooks/use-session-filter-params", () => ({
  ...actualParams,
  useSessionFilterParams: () => [
    {
      search,
      repositoryId: null,
      userId: null,
      machineId: null,
      model: null,
      accountOrganizationUuid: null,
      accountId: null,
      ended: null,
      page: 1,
    },
    async () => undefined,
  ],
}));
afterAll(() => {
  mock.module("@/lib/identity/identity-context", () => actualIdentity);
  mock.module("../hooks/use-sessions", () => actualSessions);
  mock.module("../hooks/use-session-filter-params", () => actualParams);
  mock.module("@/features/accounts/hooks/use-accounts", () => actualAccounts);
});

const { SessionWall } = await import("./session-wall");

const wall = appMessages.sessions.wall;

function render(): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider
      locale="en"
      messages={{ ...sharedMessages, ...appMessages }}
      timeZone="UTC"
    >
      <SessionWall />
    </NextIntlClientProvider>
  );
}

const escaped = (text: string): string => text.replace(/'/g, "&#x27;");

describe("the wall texts by role", () => {
  test("a MEMBER reads the Own description and empty text", () => {
    admin = false;
    search = null;
    const html = render();
    expect(html).toContain(escaped(wall.descriptionOwn));
    expect(html).toContain(escaped(wall.emptyDescriptionOwn));
    expect(html).not.toContain(escaped(wall.description));
  });

  test("a MEMBER with a search reads the Own filtered text", () => {
    admin = false;
    search = "fix";
    expect(render()).toContain(escaped(wall.filteredDescriptionOwn));
  });

  test("an ADMIN reads the plain texts", () => {
    admin = true;
    search = null;
    const html = render();
    expect(html).toContain(escaped(wall.description));
    expect(html).toContain(escaped(wall.emptyDescription));
    expect(html).not.toContain(escaped(wall.descriptionOwn));
  });
});
