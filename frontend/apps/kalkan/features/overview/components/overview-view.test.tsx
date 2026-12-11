import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";

// The overview reads the page tree and the recent list. Both hooks are
// replaced, the translator prints its key and values, and the dates print
// their raw value, so the test reads which state each part shows.
type QueryState = {
  data?: { success: boolean; data: unknown[] };
  isError: boolean;
  error?: unknown;
};

let tree: QueryState;
let recent: QueryState;
let recentLimits: number[];

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualIntl = { ...(await import("next-intl")) };
const actualPages = { ...(await import("@/features/pages/hooks/use-pages")) };
const actualDates = { ...(await import("@oba/shared/i18n/use-date-format")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

mock.module("next-intl", () => ({
  ...actualIntl,
  useLocale: () => "en",
  useTranslations: () => (key: string, values?: Record<string, unknown>) =>
    values ? `${key}(${Object.values(values).join(",")})` : key,
}));
mock.module("@/features/pages/hooks/use-pages", () => ({
  ...actualPages,
  usePageTree: () => ({ ...tree, refetch: async () => undefined }),
  useRecentPages: (limit: number) => {
    recentLimits.push(limit);
    return { ...recent, refetch: async () => undefined };
  },
}));
mock.module("@oba/shared/i18n/use-date-format", () => ({
  ...actualDates,
  useDateFormat: () => ({
    formatDate: (value: string) => `date:${value}`,
    formatDateTime: (value: string) => `dateTime:${value}`,
  }),
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({
    href,
    children,
    className,
  }: {
    href: string;
    children: ReactNode;
    className?: string;
  }) => (
    <a href={href} className={className}>
      {children}
    </a>
  ),
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("@/features/pages/hooks/use-pages", () => actualPages);
  mock.module("@oba/shared/i18n/use-date-format", () => actualDates);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { OverviewView } = await import("./overview-view");

function treePage(id: string, slug: string, parentId: string | null, position = 0) {
  return {
    id,
    parentId,
    rootId: parentId === null ? null : "root-policies",
    slug,
    path: slug,
    position,
    compliance: false,
    titles: parentId === null ? { EN: `Title ${slug}` } : {},
    level: parentId === null ? "VIEW" : null,
  };
}

const loading: QueryState = { isError: false };
const loaded = (data: unknown[]): QueryState => ({ data: { success: true, data }, isError: false });

beforeEach(() => {
  tree = loading;
  recent = loading;
  recentLimits = [];
});

describe("OverviewView", () => {
  test("shows the loading outline while the tree and the recent list load", () => {
    const html = renderToStaticMarkup(<OverviewView />);

    expect(html).toContain('aria-label="loading"');
    expect(html).toContain('aria-label="recentLoading"');
    expect(recentLimits).toEqual([10]);
  });

  test("shows a card per visible space in root order, with its title and page count", () => {
    tree = loaded([
      treePage("root-policies", "policies", null, 1),
      treePage("p1", "access", "root-policies"),
      treePage("p2", "backup", "p1"),
      treePage("root-company", "company", null, 0),
    ]);
    recent = loaded([]);

    const html = renderToStaticMarkup(<OverviewView />);

    expect(html).toContain('href="/policies"');
    expect(html).toContain("Title policies");
    expect(html).toContain("pageCount(2)");
    expect(html.indexOf('href="/company"')).toBeLessThan(html.indexOf('href="/policies"'));
    expect(html).not.toContain('href="/incentives"');
    expect(html).not.toContain("groups.");
    expect(html).toContain("recentEmpty");
  });

  test("says no space is visible and shows no card when the tree is empty", () => {
    tree = loaded([]);
    recent = loaded([]);

    const html = renderToStaticMarkup(<OverviewView />);

    // The translator prints its key, so the key stands for the en.overview.empty text.
    expect(html).toContain(">empty<");
    expect(html).toContain(">emptyHint<");
    expect(html).not.toContain("pageCount");
    expect(html).not.toContain("<a ");
  });

  test("lists the recent changes with space, time and author, linking to each page", () => {
    tree = loaded([treePage("root-policies", "policies", null)]);
    recent = loaded([
      {
        id: "page-1",
        title: "Access policy",
        path: "policies/access",
        rootSlug: "Policies",
        updatedAt: "2026-11-20T10:00:00Z",
        updatedByName: "Ayşe",
      },
      {
        id: "page-2",
        title: null,
        path: "drafts/scope",
        rootSlug: "drafts",
        updatedAt: "2026-11-19T10:00:00Z",
        updatedByName: null,
      },
    ]);

    const html = renderToStaticMarkup(<OverviewView />);

    expect(html).toContain('href="/pages/page-1"');
    expect(html).toContain("Access policy");
    expect(html).toContain("Title policies");
    expect(html).toContain(">drafts<");
    expect(html).toContain("dateTime:2026-11-20T10:00:00Z");
    expect(html).toContain("Ayşe");
    expect(html).toContain(">scope<");
    expect(html).toContain("unknownUser");
    // The sidebar leads to the full list, so the card repeats no link to it.
    expect(html).not.toContain('href="/recent"');
  });

  test("shows a retry for each part that failed to load", () => {
    tree = { isError: true, error: new Error("tree down") };
    recent = { isError: true, error: new Error("recent down") };

    const html = renderToStaticMarkup(<OverviewView />);

    expect(html).toContain("tree down");
    expect(html).toContain("recentLoadError");
    expect(html).toContain("recent down");
  });
});
