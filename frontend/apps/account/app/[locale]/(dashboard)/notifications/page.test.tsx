import { afterAll, afterEach, beforeEach, describe, expect, mock, spyOn, test } from "bun:test";
import type { ReactElement } from "react";
import { QueryClientProvider, type QueryClient } from "@tanstack/react-query";
import { createTranslator, NextIntlClientProvider } from "next-intl";
import { NuqsTestingAdapter } from "nuqs/adapters/testing";
import { renderToStaticMarkup } from "react-dom/server";
import type { InboxListFilters, InboxNotification } from "@oba/shared/features/inbox";
import sharedEn from "@oba/shared/locales/en";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { RuntimeConfigProvider } from "@oba/shared/providers/RuntimeConfigProvider";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import { Locale } from "@oba/shared/types";
import accountEn from "../../../../locales/en.json";

// The HTTP client, both readings of the session and the server's translator are
// stand-ins. The prefetch, the hydration, the list and the messages are real.
type Config = { headers: Record<string, string>; params?: InboxListFilters };

let organizationId: string | null;
let requests: string[];
let listAnswer: () => Promise<unknown>;

const messages = { ...sharedEn, ...accountEn };
const t = messages.notifications;

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualClient = { ...(await import("@oba/shared/api/client")) };
const actualServerAuth = { ...(await import("@oba/shared/libs/auth")) };
const actualClientAuth = { ...(await import("next-auth/react")) };
const actualServerIntl = { ...(await import("next-intl/server")) };

mock.module("@oba/shared/api/client", () => ({
  ...actualClient,
  api: {
    get: async (_url: string, { headers, params }: Config) => {
      const organization = headers["X-Organization-ID"];
      requests.push(params ? `list ${organization} ${JSON.stringify(params)}` : "count");
      return {
        data: params ? await listAnswer() : { success: true, data: { unreadCount: 1 } },
      };
    },
  },
}));
mock.module("@oba/shared/libs/auth", () => ({
  ...actualServerAuth,
  auth: async () => ({ user: { defaultOrganizationId: organizationId } }),
}));
// The browser has not read its session yet, as on the first render of a page load.
mock.module("next-auth/react", () => ({
  ...actualClientAuth,
  useSession: () => ({ status: "loading", data: null }),
}));
mock.module("next-intl/server", () => ({
  ...actualServerIntl,
  getTranslations: async (namespace: "notifications") =>
    createTranslator({ locale: Locale.EN, messages, namespace }),
}));

afterAll(() => {
  mock.module("@oba/shared/api/client", () => actualClient);
  mock.module("@oba/shared/libs/auth", () => actualServerAuth);
  mock.module("next-auth/react", () => actualClientAuth);
  mock.module("next-intl/server", () => actualServerIntl);
});

const { INBOX_KEYS } = await import("@oba/shared/features/inbox");
const { default: Page, generateMetadata } = await import("./page");

const CONFIG = {
  apiBaseUrl: "https://api.example.test",
  baseUrl: "https://account.example.test",
  appUrls: {
    kazan: "https://kazan.example.test",
    skills: "https://skills.example.test",
    kalkan: "https://kalkan.example.test",
    otak: "https://otak.example.test",
    drive: "https://drive.example.test",
    chat: "https://chat.example.test",
    mail: "https://mail.example.test",
    ulak: "https://ulak.example.test",
    account: "https://account.example.test",
  },
  vaultUrl: "https://vault.example.test",
};
const ROW: InboxNotification = {
  id: "11111111-1111-1111-1111-111111111111",
  app: "KAZAN",
  kind: "TICKET_ASSIGNED",
  subject: "Fix the login",
  path: "/tickets/1",
  actor: { id: "22222222-2222-2222-2222-222222222222", displayName: "Ada" },
  createdAt: "2026-01-02T12:00:00Z",
  readAt: null,
};
const ANSWER = {
  success: true,
  data: [ROW],
  pagination: { currentPage: 2, totalPages: 3, totalElements: 60 },
};
const FILTERED = { unread: "true", page: "2" };
const FILTERED_QUERY = { page: 2, amount: 25, unread: true };
const FILTERED_REQUEST = `list org-1 ${JSON.stringify(FILTERED_QUERY)}`;

let client: QueryClient;
let logged: ReturnType<typeof spyOn<Console, "error">>;

/** What the server sends for this URL, inside the providers of the app's layouts. */
async function visit(searchParams: Record<string, string> = {}): Promise<ReactElement> {
  const page = await Page({ searchParams: Promise.resolve(searchParams) });
  return (
    <RuntimeConfigProvider config={CONFIG}>
      <NextIntlClientProvider
        locale={Locale.EN}
        messages={messages}
        timeZone="UTC"
        onError={(error) => {
          throw error;
        }}
      >
        <QueryClientProvider client={client}>
          <NuqsTestingAdapter hasMemory searchParams={searchParams}>
            {page}
          </NuqsTestingAdapter>
        </QueryClientProvider>
      </NextIntlClientProvider>
    </RuntimeConfigProvider>
  );
}

beforeEach(() => {
  client = makeQueryClient();
  organizationId = "org-1";
  requests = [];
  listAnswer = async () => ANSWER;
  logged = spyOn(console, "error").mockImplementation(() => undefined);
});

afterEach(async () => {
  await cleanup();
  client.clear();
  logged.mockRestore();
});

describe("notifications page", () => {
  test("the first frame holds the prefetched rows before the client has a session", async () => {
    const html = renderToStaticMarkup(await visit(FILTERED));

    expect(html).toContain("Fix the login");
    expect(html).toContain("Page 2 of 3 · 60 notifications");
    expect(html).not.toContain('aria-busy="true"');
    expect(requests).toEqual([FILTERED_REQUEST]);
  });

  test("hands the client the whole answer under the key of the URL's page and filter", async () => {
    renderToStaticMarkup(await visit(FILTERED));

    const key = INBOX_KEYS.list("org-1", FILTERED_QUERY);
    expect(client.getQueryData<unknown>(key)).toEqual(ANSWER);
  });

  test("the mounted list shows the prefetched rows and does not request them again", async () => {
    const screen = await renderLive(await visit(FILTERED));
    await screen.settle();

    expect(screen.byTag("li").map((row) => row.text)).toEqual([
      expect.stringContaining("Fix the login"),
    ]);
    // The unread count is not prefetched: its request proves that the effects ran.
    expect(requests).toEqual([FILTERED_REQUEST, "count"]);
    expect(logged).not.toHaveBeenCalled();
  });

  test("a failed prefetch leaves the list to the client", async () => {
    listAnswer = async () => {
      throw new Error("The server is down.");
    };
    const page = await visit();
    listAnswer = async () => ({ success: true, data: [ROW] });

    const screen = await renderLive(page);
    await screen.settle();

    expect(requests.filter((request) => request.startsWith("list"))).toHaveLength(2);
    expect(screen.byTag("li")).toHaveLength(1);
    expect(logged).toHaveBeenCalledTimes(1);
  });

  test("without an organization sends nothing and says so", async () => {
    organizationId = null;

    const screen = await renderLive(await visit());
    await screen.settle();

    expect(screen.byText(t.noOrganization.title)).not.toBeNull();
    expect(requests).toEqual([]);
  });

  test("names the tab after the page", async () => {
    expect(await generateMetadata()).toEqual({ title: t.title, description: t.subtitle });
  });
});
