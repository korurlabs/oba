import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { act, type ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { ApiError } from "@oba/shared/api/axios";
import { mayLanguageSwitch } from "@oba/shared/libs/i18n/language-switch-guard";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import tr from "@/locales/tr.json";
import { PAGE_LIMITS, type PageDetail, type PageListItem, type PageTrashItem } from "../schemas";

// The page, the tree, the trash and the role are fixed values; the view, its
// states and the messages are real. The editor body, the attachment list and
// the mentions panel are stand-ins: the first loads Tiptap lazily in the
// browser only, the other two are shared components with their own tests.
type PageState = { data?: PageDetail; error?: unknown };

let pageState: PageState;
let trash: PageTrashItem[];
let tree: PageListItem[];
let isMember: boolean;

const actualPages = { ...(await import("../hooks/use-pages")) };
const actualRoles = { ...(await import("@/hooks/use-is-organization-admin")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualBody = { ...(await import("./page-markdown-body")) };
const actualAttachments = { ...(await import("./page-attachments-card")) };
const actualMentions = { ...(await import("@oba/shared/features/mentions")) };

type Update = Parameters<ReturnType<typeof actualPages.useUpdatePage>["mutate"]>;
let updates: Update[];
let refetch: () => Promise<void>;

const idleMutation = { mutate: () => undefined, isPending: false, error: null };

mock.module("../hooks/use-pages", () => ({
  ...actualPages,
  usePage: () => ({
    data: pageState.data ? { data: pageState.data } : undefined,
    isError: pageState.error !== undefined,
    error: pageState.error ?? null,
    refetch: () => refetch(),
  }),
  usePageTree: () => ({ data: { data: tree } }),
  useTrash: () => ({ data: { data: trash } }),
  useDeletePage: () => idleMutation,
  useUpdatePage: () => ({
    ...idleMutation,
    mutate: (...update: Update) => {
      updates.push(update);
    },
  }),
  useRestorePage: () => idleMutation,
}));
mock.module("@/hooks/use-is-organization-admin", () => ({
  ...actualRoles,
  useIsOrganizationMember: () => isMember,
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  useRouter: () => ({ replace: () => undefined, push: () => undefined }),
  Link: ({
    href,
    children,
    ...rest
  }: {
    href: string | { pathname: string; query?: Record<string, string> };
    children: ReactNode;
  }) => {
    const target =
      typeof href === "string"
        ? href
        : `${href.pathname}?${new URLSearchParams(href.query ?? {}).toString()}`;
    return (
      <a href={target} {...rest}>
        {children}
      </a>
    );
  },
}));
mock.module("./page-markdown-body", () => ({
  ...actualBody,
  PageMarkdownBody: ({ markdown }: { markdown: string }) => <div data-body="">{markdown}</div>,
  EditablePageBody: ({
    markdown,
    onChange,
  }: {
    markdown: string;
    onChange: (markdown: string) => void;
  }) => (
    <textarea
      aria-label="Body"
      value={markdown}
      onChange={(event) => onChange(event.target.value)}
    />
  ),
}));
mock.module("./page-attachments-card", () => ({
  ...actualAttachments,
  PageAttachmentsCard: ({ pageId }: { pageId: string }) => <div data-attachments={pageId} />,
}));
mock.module("@oba/shared/features/mentions", () => ({
  ...actualMentions,
  MentionedInPanel: ({ type, id }: { type: string; id: string }) => (
    <div data-mentioned-in={`${type}:${id}`} />
  ),
}));

afterAll(() => {
  mock.module("../hooks/use-pages", () => actualPages);
  mock.module("@/hooks/use-is-organization-admin", () => actualRoles);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("./page-markdown-body", () => actualBody);
  mock.module("./page-attachments-card", () => actualAttachments);
  mock.module("@oba/shared/features/mentions", () => actualMentions);
});

// The menu opens in a portal that a static render leaves out, so its content
// is drawn in place here, with a delete that can be pressed.
const actualMenu = { ...(await import("@oba/ui/sky/dropdown-menu")) };
const InPlace = ({ children }: { children?: ReactNode }) => <>{children}</>;
mock.module("@oba/ui/sky/dropdown-menu", () => ({
  ...actualMenu,
  DropdownMenu: InPlace,
  DropdownMenuTrigger: InPlace,
  DropdownMenuContent: ({ children }: { children?: ReactNode }) => (
    <div data-menu="">{children}</div>
  ),
  DropdownMenuItem: ({
    asChild,
    children,
    onSelect,
  }: {
    asChild?: boolean;
    children?: ReactNode;
    onSelect?: () => void;
  }) =>
    asChild ? (
      <>{children}</>
    ) : (
      <button type="button" data-menu-item="" onClick={onSelect}>
        {children}
      </button>
    ),
  DropdownMenuGroup: InPlace,
  DropdownMenuSeparator: () => <hr />,
}));
// The dialog has its own component; what matters here is when it opens.
const actualDialog = { ...(await import("./delete-page-dialog")) };
mock.module("./delete-page-dialog", () => ({
  ...actualDialog,
  DeletePageDialog: ({ open }: { open: boolean }) => (open ? <div data-confirm-delete="" /> : null),
}));

afterAll(() => {
  mock.module("@oba/ui/sky/dropdown-menu", () => actualMenu);
  mock.module("./delete-page-dialog", () => actualDialog);
});

const { PageView } = await import("./page-view");

const ROOT: PageListItem = {
  id: "root",
  parentId: null,
  rootId: null,
  slug: "policies",
  path: "policies",
  position: 0,
  compliance: false,
  titles: { EN: "Policy" },
  level: "EDIT",
};
const PARENT: PageListItem = {
  ...ROOT,
  id: "parent",
  parentId: "root",
  rootId: "root",
  slug: "access",
  path: "policies/access",
  titles: { EN: "Access control", TR: "Erişim kontrolü" },
  level: null,
};
const CHILD: PageListItem = { ...PARENT, id: "child", parentId: "parent", slug: "review" };

function detail(overrides: Partial<PageDetail> = {}): PageDetail {
  return {
    id: "child",
    parentId: "parent",
    rootId: "root",
    slug: "review",
    path: "policies/access/review",
    compliance: true,
    version: 3,
    level: "EDIT",
    updatedAt: "2026-11-20T10:00:00Z",
    translations: [
      {
        locale: "EN",
        title: "Access review",
        body: "# Quarterly review",
        updatedAt: "2026-11-20T10:00:00Z",
        updatedByName: "Ayla Demir",
      },
      {
        locale: "TR",
        title: "Erişim gözden geçirmesi",
        body: "# Üç aylık gözden geçirme",
        updatedAt: "2026-11-20T10:00:00Z",
        updatedByName: null,
      },
    ],
    ...overrides,
  };
}

function view(locale: "en" | "tr" = "en") {
  return (
    <QueryClientProvider client={new QueryClient()}>
      <NextIntlClientProvider locale={locale} messages={locale === "en" ? en : tr} timeZone="UTC">
        <PageView pageId="child" />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
}

function render(locale: "en" | "tr" = "en"): string {
  return renderToStaticMarkup(view(locale));
}

beforeEach(() => {
  pageState = { data: detail() };
  trash = [];
  tree = [ROOT, PARENT, CHILD];
  isMember = true;
  updates = [];
  refetch = async () => undefined;
});

describe("page view states", () => {
  test("shows the outline while the page loads", () => {
    pageState = {};
    expect(render()).toContain('aria-label="Loading the page"');
  });

  test("answers a missing page with the not-found state, leaving the way out to the sidebar", () => {
    pageState = { error: new ApiError("Not found", { status: 404, code: "KLK_NOT_001" }) };
    const html = render();
    expect(html).toContain("Page not found");
    expect(html).not.toContain('href="/"');
    expect(html).not.toContain("Restore page");
  });

  test("offers the restore when the missing page is in the caller's trash", () => {
    pageState = { error: new ApiError("Not found", { status: 404, code: "KLK_NOT_001" }) };
    trash = [
      {
        id: "child",
        title: "Access review",
        path: "policies/access/review",
        deletedAt: "2026-11-21T09:00:00Z",
        deletedByName: "Ayla Demir",
        descendantCount: 0,
      },
    ];
    const html = render();
    expect(html).toContain("This page is in the trash");
    expect(html).toContain("Restore page");
  });

  test("shows the no-access state for a refused level", () => {
    pageState = { error: new ApiError("Forbidden", { status: 403, code: "KLK_SEC_001" }) };
    expect(render()).toContain("No access to this page");
  });

  test("shows any other failure with a retry", () => {
    pageState = { error: new ApiError("Boom", { status: 500 }) };
    const html = render();
    expect(html).toContain("The page could not be loaded");
    expect(html).toContain("Try again");
  });
});

describe("page content", () => {
  test("reads the English translation for an English interface", () => {
    const html = render("en");
    expect(html).toContain("Access review");
    expect(html).toContain("# Quarterly review");
    expect(html).toContain("by Ayla Demir");
    expect(html).toContain(">Compliance<");
    expect(html).toContain('data-attachments="child"');
  });

  test("leaves the page's own name out of the trail on a phone", () => {
    expect(render("en")).toMatch(
      /<li[^>]*class="[^"]*max-md:hidden[^"]*"><span[^>]*aria-current="page"[^>]*>Access review</
    );
  });

  test("reads the Turkish translation for a Turkish interface", () => {
    const html = render("tr");
    expect(html).toContain("Erişim gözden geçirmesi");
    expect(html).toContain("# Üç aylık gözden geçirme");
  });

  test("falls back to the other language and says so", () => {
    pageState = {
      data: detail({ translations: detail().translations.filter((t) => t.locale === "EN") }),
    };
    const html = render("tr");
    expect(html).toContain("# Quarterly review");
    expect(html).toContain('role="note"');
  });

  test("sets the title and body unframed in one centred column, actions beside the title", () => {
    pageState = {
      data: detail({ translations: detail().translations.filter((t) => t.locale === "EN") }),
    };
    const html = render("tr");
    const column = html.slice(html.indexOf("mx-auto flex w-full max-w-3xl"));
    expect(html).not.toContain('data-slot="card"');
    expect(column).toContain('data-slot="page-heading"');
    expect(html.slice(0, html.indexOf("mx-auto flex w-full max-w-3xl"))).not.toContain("/edit");
    const heading = column.slice(0, column.indexOf('role="note"'));
    expect(heading).toContain('href="/pages/child/edit"');
    expect(heading).toContain('aria-label="Diğer işlemler"');
    expect(column).toContain('role="note"');
    expect(column).toContain('<article class="mt-4"><textarea aria-label="Body">');
    expect(column).toContain('data-attachments="child"');
  });

  test("shows what mentions the page below its attachments", () => {
    const html = render();
    const panel = html.indexOf('data-mentioned-in="KALKAN_PAGE:child"');
    expect(panel).toBeGreaterThan(html.indexOf('data-attachments="child"'));
  });

  test("tells a reader when the page has no body yet", () => {
    pageState = {
      data: detail({
        level: "VIEW",
        translations: detail().translations.map((translation) => ({ ...translation, body: "" })),
      }),
    };
    expect(render()).toContain("This page has no content yet.");
  });

  test("traces the page from its section through its parent", () => {
    const html = render();
    expect(html).toContain('href="/policies"');
    expect(html).toContain('href="/pages/parent"');
    expect(html.indexOf('href="/policies"')).toBeLessThan(html.indexOf('href="/pages/parent"'));
  });

  test("gives an editor the settings, new subpage and delete actions", () => {
    const html = render();
    expect(html).toContain('href="/pages/child/edit"');
    expect(html).toContain('href="/pages/new?parent=child"');
    expect(html).toContain("Delete</button>");
  });

  test("keeps a reader's page read-only", () => {
    pageState = { data: detail({ level: "VIEW" }) };
    const html = render();
    expect(html).not.toContain("<textarea");
    expect(html).toContain('<div data-body=""># Quarterly review</div>');
    expect(html).not.toContain("/edit");
    expect(html).not.toContain("/pages/new");
    expect(html).not.toContain("Delete</button>");
  });

  test("links every reader to the page history", () => {
    pageState = { data: detail({ level: "VIEW" }) };
    expect(render()).toContain('href="/pages/child/history"');
  });

  test("links the access screen on a section's root for a manager only", () => {
    pageState = { data: detail({ id: "root", parentId: null, rootId: null, level: "MANAGE" }) };
    expect(render()).toContain('href="/pages/root/permissions"');
    pageState = { data: detail({ id: "root", parentId: null, rootId: null, level: "EDIT" }) };
    expect(render()).not.toContain("/permissions");
    pageState = { data: detail({ level: "MANAGE" }) };
    expect(render()).not.toContain("/permissions");
  });

  test("lets only a manager delete a section's root page", () => {
    pageState = { data: detail({ id: "root", parentId: null, rootId: null, level: "EDIT" }) };
    const html = render();
    expect(html).toContain('href="/pages/root/edit"');
    expect(html).not.toContain("Delete</button>");
  });

  test("switches language only on a page that has both", () => {
    expect(render()).toContain('aria-label="Content language"');
    pageState = {
      data: detail({ translations: detail().translations.filter((t) => t.locale === "EN") }),
    };
    expect(render()).not.toContain('aria-label="Content language"');
  });

  test("shows a reader only the history in the menu", () => {
    pageState = { data: detail({ level: "VIEW" }) };
    const html = render();
    const menu = html.slice(html.indexOf("data-menu"));
    expect(menu).toContain('href="/pages/child/history"');
    expect(menu).not.toContain("<hr/>");
    expect(menu).not.toContain("data-menu-item");
  });

  test("offers an editor the language the page is missing", () => {
    const english = detail().translations.filter((t) => t.locale === "EN");
    expect(render()).not.toContain("Add Türkçe version");
    pageState = { data: detail({ translations: english }) };
    expect(render()).toContain("Add Türkçe version");
    pageState = { data: detail({ translations: english, level: "VIEW" }) };
    expect(render()).not.toContain("Add Türkçe version");
  });

  test("asks before it deletes the page", async () => {
    const screen = await renderLive(view());
    expect(screen.byAttribute("data-confirm-delete", "")).toHaveLength(0);
    await screen.byAttribute("data-menu-item", "")[0]?.click();
    expect(screen.byAttribute("data-confirm-delete", "")).toHaveLength(1);
    await cleanup();
  });
});

describe("editing the page in place", () => {
  const open = async () => {
    const screen = await renderLive(view());
    const field = (label: string) => {
      const [found] = screen.byAttribute("aria-label", label);
      if (!found) throw new Error(`No field ${label}`);
      return found;
    };
    const button = (text: string) =>
      screen.byTag("button").find((candidate) => candidate.text === text);
    return { screen, field, button };
  };

  /** The server answers the last save with a version conflict. */
  const refuseSave = async () => {
    const refused = new ApiError("Conflict", { status: 409, code: "KLK_STA_002" });
    const [update, options] = updates[0] ?? [];
    if (!update || !options?.onError) throw new Error("Nothing was saved");
    const { onError } = options as unknown as { onError: (error: unknown) => void };
    await act(async () => onError(refused));
  };

  afterEach(cleanup);

  test("shows no save bar until something changes, nor after it is changed back", async () => {
    const { field, button } = await open();
    expect(button("Save page")).toBeUndefined();
    await field("Body").change("# Yearly review");
    expect(button("Save page")).toBeDefined();
    await field("Body").change("# Quarterly review");
    expect(button("Save page")).toBeUndefined();
  });

  test("saves only the language that changed, against the version it started from", async () => {
    const { field, button } = await open();
    await field("Page title").change(" Yearly\nreview ");
    await field("Body").change("# Yearly");
    await button("Save page")?.click();
    expect(updates.map(([update]) => update)).toEqual([
      {
        pageId: "child",
        data: {
          version: 3,
          translations: [{ locale: "EN", title: "Yearly review", body: "# Yearly" }],
        },
      },
    ]);
  });

  test("puts the stored text back on discard", async () => {
    const { field, button } = await open();
    await field("Page title").change("Other");
    await field("Body").change("Other text");
    await button("Discard changes")?.click();
    expect(button("Save page")).toBeUndefined();
    expect(field("Body").value).toBe("# Quarterly review");
    expect(field("Page title").value).toBe("Access review");
    expect(updates).toEqual([]);
  });

  test.each([
    ["an empty title", " ", en.pageForm.errors.titleKept],
    ["a title over the limit", "x".repeat(PAGE_LIMITS.titleMax + 1), en.pageForm.errors.titleMax],
  ])("warns for %s and does not save it", async (_name, title, warning) => {
    const { screen, field, button } = await open();
    expect(screen.text()).not.toContain(warning);
    await field("Page title").change(title);
    expect(screen.text()).toContain(warning);
    await button("Save page")?.click();
    expect(updates).toEqual([]);
  });

  test("keeps the text when someone else saved first", async () => {
    const { screen, field, button } = await open();
    await field("Body").change("Mine");
    await button("Save page")?.click();
    await refuseSave();
    expect(screen.text()).toContain(en.pageForm.conflict.description);
    expect(field("Body").value).toBe("Mine");
    await button("Save page")?.click();
    expect(updates).toHaveLength(1);
  });

  test("loads the newer version when the text is discarded after a conflict", async () => {
    const { screen, field, button } = await open();
    await field("Body").change("Mine");
    await button("Save page")?.click();
    await refuseSave();
    refetch = async () => {
      const [english, turkish] = detail().translations;
      if (!english || !turkish) throw new Error("No translations");
      pageState = {
        data: detail({ version: 4, translations: [{ ...english, body: "Theirs" }, turkish] }),
      };
    };
    await button("Discard changes")?.click();
    // The query, a fixed value here, would draw the page again by itself.
    await screen.rerender(view());
    await screen.settle();
    expect(screen.text()).not.toContain(en.pageForm.conflict.description);
    expect(field("Body").value).toBe("Theirs");
    await field("Body").change("Mine again");
    await button("Save page")?.click();
    expect(updates[1]?.[0].data.version).toBe(4);
  });

  test("keeps the text and the notice when the newer version does not load", async () => {
    const { screen, field, button } = await open();
    await field("Body").change("Mine");
    await button("Save page")?.click();
    await refuseSave();
    const offline = new Error("offline");
    refetch = async () => {
      throw offline;
    };
    const { warn } = console;
    const warnings: unknown[][] = [];
    console.warn = (...parts: unknown[]) => void warnings.push(parts);
    try {
      await button("Discard changes")?.click();
      await screen.settle();
    } finally {
      console.warn = warn;
    }
    expect(warnings.map((parts) => parts.at(-1))).toEqual([offline]);
    expect(screen.text()).toContain(en.pageForm.conflict.description);
    expect(field("Body").value).toBe("Mine");
  });

  test("asks before another interface language drops the text, and only then", async () => {
    const { field, button } = await open();
    const asked: unknown[] = [];
    Object.assign(window, { confirm: (question: unknown) => asked.push(question) === 0 });
    expect(mayLanguageSwitch()).toBe(true);
    await field("Body").change("Mine");
    expect(mayLanguageSwitch()).toBe(false);
    expect(asked).toEqual([en.pageView.leaveQuestion]);
    await button("Discard changes")?.click();
    expect(mayLanguageSwitch()).toBe(true);
  });
});
