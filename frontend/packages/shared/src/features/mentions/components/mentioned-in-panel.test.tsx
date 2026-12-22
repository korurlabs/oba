import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";

import { ApiError } from "../../../api/axios";
import { Locale } from "../../../types";
import en from "../../../locales/en.json";
import { cleanup, renderLive } from "../../../testing/live-render";
import type { MentionSource, MentionTarget } from "../schemas";

// The query and the organization are stand-ins; the panel, its links and its
// messages are real. Each test sets the state the query is in.
type QueryState = {
  data?: MentionSource[];
  error: Error | null;
  isPending: boolean;
  isError: boolean;
  isFetching: boolean;
};

let organizationId: string | null;
let queryState: QueryState;
let queryArguments: unknown[] | undefined;
let refetches: number;

const actualMentions = { ...(await import("../hooks/use-mentions")) };
const actualOrganization = {
  ...(await import("../../organizations/hooks/use-organization-id")),
};

mock.module("../hooks/use-mentions", () => ({
  ...actualMentions,
  useMentionedIn: (...args: unknown[]) => {
    queryArguments = args;
    return {
      ...queryState,
      refetch: () => {
        refetches += 1;
        return Promise.resolve();
      },
    };
  },
}));
mock.module("../../organizations/hooks/use-organization-id", () => ({
  ...actualOrganization,
  useOrganizationId: () => organizationId,
}));

// Every app gets its own origin, so that a link to the wrong app cannot pass.
const ORIGINS = {
  KAZAN_URL: "https://kazan.example.test",
  KALKAN_URL: "https://kalkan.example.test",
};
const savedOrigins = new Map(Object.keys(ORIGINS).map((key) => [key, process.env[key]]));

beforeAll(() => {
  Object.assign(process.env, ORIGINS);
});

afterAll(() => {
  mock.module("../hooks/use-mentions", () => actualMentions);
  mock.module("../../organizations/hooks/use-organization-id", () => actualOrganization);
  for (const [key, value] of savedOrigins) {
    if (value === undefined) delete process.env[key];
    else process.env[key] = value;
  }
});

const { MentionedInPanel } = await import("./mentioned-in-panel");

const t = en.mentions;
const ID = "11111111-1111-1111-1111-111111111111";

const TICKET: MentionTarget = {
  type: "TICKET",
  id: "22222222-2222-2222-2222-222222222222",
  label: "OBA-1 Upgrade OpenSSL",
  app: "KAZAN",
  path: "/ticket/OBA-1",
};
const PAGE: MentionTarget = {
  type: "KALKAN_PAGE",
  id: "33333333-3333-3333-3333-333333333333",
  label: "Release checklist",
  app: "KALKAN",
  path: "/pages/33333333-3333-3333-3333-333333333333",
};

function rows(...sources: MentionTarget[]): MentionSource[] {
  return sources.map((source) => ({ source, mentionedAt: "2026-01-02T03:04:05Z" }));
}

function answered(data: MentionSource[]): QueryState {
  return { data, error: null, isPending: false, isError: false, isFetching: false };
}

function failed(error: Error, data?: MentionSource[]): QueryState {
  return { data, error, isPending: false, isError: true, isFetching: false };
}

function panel(): ReactElement {
  return (
    <NextIntlClientProvider locale={Locale.EN} messages={en} timeZone="UTC">
      <MentionedInPanel type="DOCUMENT" id={ID} />
    </NextIntlClientProvider>
  );
}

function markup(): string {
  return renderToStaticMarkup(panel());
}

beforeEach(() => {
  organizationId = "org-1";
  queryState = answered([]);
  queryArguments = undefined;
  refetches = 0;
});

afterEach(cleanup);

describe("MentionedInPanel rows", () => {
  test("lists each source in server order with its type, label and link", () => {
    queryState = answered(rows(TICKET, PAGE));
    const html = markup();

    expect(queryArguments).toEqual(["org-1", "DOCUMENT", ID]);
    expect(html).toContain(t.title);
    expect(html.match(/<li/g)).toHaveLength(2);
    expect(html.match(/<svg[^>]*aria-hidden="true"/g)).toHaveLength(2);
    expect(html).toContain(`<span class="sr-only">${t.types.TICKET}</span>`);
    expect(html).toContain(`<span class="sr-only">${t.types.KALKAN_PAGE}</span>`);
    expect(
      [...html.matchAll(/<a href="([^"]*)"[^>]*>([^<]*)<\/a>/g)].map((m) => [m[1], m[2]])
    ).toEqual([
      [ORIGINS.KAZAN_URL + TICKET.path, TICKET.label],
      [ORIGINS.KALKAN_URL + PAGE.path, PAGE.label],
    ]);
  });

  test.each<[string, Partial<MentionTarget>]>([
    ["no app", { type: "USER", app: null, path: "" }],
    ["no app but a path", { app: null }],
    ["an unknown app", { app: "NEW_APP" }],
    ["an unsafe path", { path: "//evil.example" }],
  ])("shows a source with %s as plain text", (_case, change) => {
    queryState = answered(rows({ ...TICKET, ...change }));
    const html = markup();

    expect(html).toContain(`>${TICKET.label}</span>`);
    expect(html).not.toContain("<a");
  });

  test("names a type it does not know as an item, and still links it", () => {
    queryState = answered(rows({ ...TICKET, type: "NEW_TYPE" }));
    const html = markup();

    expect(html).toContain(`<span class="sr-only">${t.types.OTHER}</span>`);
    expect(html).toContain(`href="${ORIGINS.KAZAN_URL}${TICKET.path}"`);
  });

  test("offers no control on a list with rows", () => {
    queryState = answered(rows(TICKET));

    expect(markup()).not.toContain("<button");
  });
});

describe("MentionedInPanel states", () => {
  test("shows only the loading placeholder while loading", () => {
    queryState = {
      error: null,
      isPending: true,
      isError: false,
      isFetching: true,
    };
    const html = markup();

    expect(html).toContain(t.title);
    expect(html).toContain('aria-busy="true"');
    expect(html.match(/data-slot="skeleton"/g)).toHaveLength(2);
    expect(html).not.toContain(t.empty);
    expect(html).not.toContain('role="alert"');
  });

  test("shows only the empty text when nothing mentions the item", () => {
    const html = markup();

    expect(html).toContain(t.empty);
    expect(html).not.toContain("aria-busy");
    expect(html).not.toContain('role="alert"');
    expect(html).not.toContain("<ul");
  });

  test.each<[string, MentionSource[] | undefined]>([
    ["no earlier answer", undefined],
    ["an earlier empty answer", []],
  ])("shows only the error when loading fails after %s", (_case, data) => {
    queryState = failed(new Error("offline"), data);
    const html = markup();

    expect(html).toContain('role="alert"');
    expect(html).toContain(t.loadError);
    expect(html).toContain(t.retry);
    expect(html).not.toContain(t.empty);
    expect(html).not.toContain("aria-busy");
    expect(html).not.toContain("<ul");
  });

  test("keeps the earlier rows below the error", () => {
    queryState = failed(new ApiError("down", { status: 500 }), rows(TICKET));
    const html = markup();

    expect(html.indexOf(t.loadError)).toBeGreaterThan(-1);
    expect(html.indexOf(TICKET.label)).toBeGreaterThan(html.indexOf(t.loadError));
  });

  test.each([401, 403])("hides the earlier rows when the error is a %d", (status) => {
    queryState = failed(new ApiError("refused", { status }), rows(TICKET));
    const html = markup();

    expect(html).toContain('role="alert"');
    expect(html).not.toContain(TICKET.label);
    expect(html).not.toContain(t.empty);
  });

  test.each<[string, MentionSource[] | undefined]>([
    ["without rows", undefined],
    ["with earlier rows", rows(TICKET)],
  ])("renders nothing for an item the member cannot read, %s", (_case, data) => {
    queryState = failed(new ApiError("missing", { status: 404, code: "MEN_NOT_001" }), data);

    expect(markup()).toBe("");
  });

  test("shows the error for any other 404", () => {
    queryState = failed(new ApiError("missing", { status: 404, code: "GEN_NOT_001" }));

    expect(markup()).toContain(t.loadError);
  });

  test("passes an empty organization id while there is none", () => {
    organizationId = null;
    markup();

    expect(queryArguments).toEqual(["", "DOCUMENT", ID]);
  });
});

// Only an error without rows is rendered live: a link reads the app origins
// from a browser config that would stay set for the test files that run later.
describe("MentionedInPanel retry", () => {
  test("fetches again once when retry is pressed", async () => {
    queryState = failed(new Error("offline"));
    const screen = await renderLive(panel());
    const [retry] = screen.byTag("button");

    expect(retry?.text).toBe(t.retry);
    expect(retry?.attribute("type")).toBe("button");
    expect(retry?.disabled).toBe(false);
    await retry?.click();
    expect(refetches).toBe(1);
  });

  test("disables retry while fetching", async () => {
    queryState = { ...failed(new Error("offline")), isFetching: true };
    const screen = await renderLive(panel());
    const [retry] = screen.byTag("button");

    expect(retry?.disabled).toBe(true);
    await retry?.click();
    expect(refetches).toBe(0);
  });
});
