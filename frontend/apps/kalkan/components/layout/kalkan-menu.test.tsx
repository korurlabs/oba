import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import { SidebarProvider } from "@oba/ui/sky/sidebar";
import en from "@/locales/en.json";
import type { PageCreateRequest, PageListItem } from "@/features/pages/schemas";

// The page tree, the user's role in the organization, the create hook and the
// router are stand-ins, and so is the move hook. The create hook records each request in `calls` and
// reports success; the tree's refetch records itself there too. The menu, the role checks, its tree nodes and field, the sidebar
// primitives and the messages are real.
type Role = "OWNER" | "ADMIN" | "MEMBER" | "GUEST";

let tree: PageListItem[] | undefined;
let treeFailed: boolean;
let role: Role;
let calls: string[];
let pushed: string[];

const actualPages = { ...(await import("@/features/pages/hooks/use-pages")) };
const actualOrganizationId = { ...(await import("@/hooks/use-organization-id")) };
const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualMove = { ...(await import("@/features/sections/hooks/use-move-section-page")) };

mock.module("@/features/pages/hooks/use-pages", () => ({
  ...actualPages,
  usePageTree: () => ({
    data: tree ? { data: tree } : undefined,
    isError: treeFailed,
    refetch: async () => {
      calls.push("refetch tree");
    },
  }),
  useCreatePage: () => ({
    isPending: false,
    mutate: (
      request: PageCreateRequest,
      options?: { onSuccess?: (response: { data?: { id: string } }) => void }
    ) => {
      calls.push(`create ${request.translations[0]?.title} under ${request.parentId}`);
      options?.onSuccess?.({ data: { id: "new-page" } });
    },
  }),
}));
mock.module("@/features/sections/hooks/use-move-section-page", () => ({
  ...actualMove,
  useMoveSectionPage: () => ({ isPending: false, mutate: () => calls.push("move") }),
}));
mock.module("@/hooks/use-organization-id", () => ({
  ...actualOrganizationId,
  useOrganizationId: () => "org-1",
}));
mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualMe,
  useGetMe: () => ({ data: { data: { organizations: [{ id: "org-1", role }] } } }),
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  useRouter: () => ({ push: (href: string) => pushed.push(href), replace: () => undefined }),
}));

afterAll(() => {
  mock.module("@/features/pages/hooks/use-pages", () => actualPages);
  mock.module("@/hooks/use-organization-id", () => actualOrganizationId);
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@/features/sections/hooks/use-move-section-page", () => actualMove);
});

const { KalkanMenu } = await import("./kalkan-menu");

function Link({ href, children, ...rest }: { href: string; children?: ReactNode }) {
  return (
    <a href={href} {...rest}>
      {children}
    </a>
  );
}

function root(slug: string, overrides: Partial<PageListItem> = {}): PageListItem {
  return {
    id: `root-${slug}`,
    parentId: null,
    rootId: null,
    slug,
    path: slug,
    position: 0,
    compliance: false,
    titles: { EN: slug },
    level: "EDIT",
    ...overrides,
  };
}

function child(parent: PageListItem, slug: string, overrides: Partial<PageListItem> = {}) {
  return root(slug, {
    id: `${parent.id}-${slug}`,
    parentId: parent.id,
    rootId: parent.rootId ?? parent.id,
    path: `${parent.path}/${slug}`,
    titles: { EN: `Page ${slug}` },
    ...overrides,
  });
}

/** Three spaces, out of root order, each with one child page so each can show a chevron. */
function fullTree(): PageListItem[] {
  return [
    root("company", { position: 2, titles: { EN: "Company", TR: "Şirket" } }),
    root("isms", { position: 0, titles: { TR: "BGYS", EN: "ISMS" } }),
    root("technology", { position: 1, titles: { EN: "Technology" } }),
  ].flatMap((space) => [space, child(space, "first")]);
}

function markup(pathname = "/"): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <SidebarProvider>
        <KalkanMenu pathname={pathname} link={Link} />
      </SidebarProvider>
    </NextIntlClientProvider>
  );
}

function menu(pathname: string) {
  return (
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <SidebarProvider>
        <KalkanMenu pathname={pathname} link={Link} />
      </SidebarProvider>
    </NextIntlClientProvider>
  );
}

const count = (html: string, needle: string) => html.split(needle).length - 1;
const expandLabel = (name: string) => `aria-label="${en.sidebar.expand.replace("{name}", name)}"`;
const addLabel = (name: string) => `aria-label="${en.sidebar.addChild.replace("{name}", name)}"`;

/** Clicks the "+" of a space, types the name and presses Enter. */
async function addUnder(screen: Screen, section: string, name: string): Promise<void> {
  await screen
    .byAttribute("aria-label", en.sidebar.addChild.replace("{name}", section))[0]
    ?.click();
  await screen.byAttribute("aria-label", en.sidebar.newChildName)[0]?.change(name);
  await screen.byTag("form")[0]?.submit();
}

const nameField = (screen: Screen) => screen.byAttribute("aria-label", en.sidebar.newChildName)[0];

beforeEach(() => {
  tree = fullTree();
  treeFailed = false;
  role = "MEMBER";
  calls = [];
  pushed = [];
});

afterEach(cleanup);

describe("KalkanMenu", () => {
  test("lists every space by its title in root order, under a Spaces label", () => {
    const html = markup();
    expect(html).not.toContain(">Overview<");
    const positions = ["ISMS", "Technology", "Company"].map((title) =>
      html.indexOf(`<span>${title}</span>`)
    );
    expect(positions.every((position) => position > -1)).toBe(true);
    expect([...positions].sort((a, b) => a - b)).toEqual(positions);
    expect(count(html, 'data-sidebar="group-label"')).toBe(1);
    expect(html.indexOf(`>${en.sidebar.spaces}<`)).toBeLessThan(positions[0] ?? -1);
    for (const slug of ["isms", "technology", "company"]) expect(html).toContain(`href="/${slug}"`);
  });

  test("names a space by its title in the content locale of the interface", () => {
    const html = renderToStaticMarkup(
      <NextIntlClientProvider locale="tr" messages={en} timeZone="UTC">
        <SidebarProvider>
          <KalkanMenu pathname="/" link={Link} />
        </SidebarProvider>
      </NextIntlClientProvider>
    );
    expect(html).toContain("<span>BGYS</span>");
    expect(html).toContain("<span>Şirket</span>");
    expect(html).toContain("<span>Technology</span>");
  });

  test("gives every space the same icon, a chevron and a plus", () => {
    const html = markup();
    expect(count(html, "lucide-folder")).toBe(3);
    for (const title of ["ISMS", "Technology", "Company"]) {
      expect(html).toContain(expandLabel(title));
      expect(html).toContain(addLabel(title));
    }
    expect(count(html, `aria-label="Show the pages of `)).toBe(3);
    expect(count(html, `aria-label="Add a page under `)).toBe(3);
  });

  test("leaves out a root the tree does not hold, as the reader holds no level on it", () => {
    tree = fullTree().filter((page) => page.slug !== "company" && page.parentId !== "root-company");
    const html = markup();
    expect(html).not.toContain("<span>Company</span>");
    expect(html).not.toContain('href="/company"');
    expect(html).toContain("<span>ISMS</span>");
  });

  test("has no New page link", () => {
    const html = markup();
    expect(html).not.toContain("New page");
    expect(html).not.toContain("/pages/new");
  });

  test("starts every space collapsed", () => {
    const html = markup();
    expect(html).not.toContain("Page first");
    expect(count(html, 'aria-expanded="false"')).toBe(6);
  });

  test("opens the ancestors of the page in view and no other branch", () => {
    const policies = root("policies");
    const access = child(policies, "access");
    const review = child(access, "review");
    const controls = root("controls", { position: 1 });
    const other = child(controls, "other");
    tree = [policies, access, review, controls, other];
    const html = markup(`/pages/${review.id}`);
    expect(html).toContain("Page access");
    expect(html).toContain("Page review");
    expect(html).not.toContain("Page other");
  });

  test("leaves a space closed while its space page or root page is in view", () => {
    expect(markup("/isms")).not.toContain("Page first");
    expect(markup("/pages/root-isms")).not.toContain("Page first");
    expect(markup("/pages/root-isms/edit")).not.toContain("Page first");
  });

  test("opens the ancestors of a child page and keeps its own children closed", () => {
    const policies = root("policies");
    const access = child(policies, "access");
    const review = child(access, "review");
    tree = [policies, access, review];
    const html = markup(`/pages/${access.id}`);
    expect(html).toContain("Page access");
    expect(html).not.toContain("Page review");
    expect(html).toContain(expandLabel("Page access"));
  });

  test("folds the branch opened for an earlier page once another page is in view", async () => {
    const policies = root("policies");
    const access = child(policies, "access");
    tree = [policies, access];
    const screen = await renderLive(menu(`/pages/${access.id}`));
    expect(screen.text()).toContain("Page access");

    await screen.rerender(menu("/policies"));
    expect(screen.text()).not.toContain("Page access");
  });

  test("keeps a row the user opened open across navigation", async () => {
    const policies = root("policies");
    const access = child(policies, "access");
    tree = [policies, access];
    const screen = await renderLive(menu("/"));
    const policyLabel = en.sidebar.expand.replace("{name}", "policies");
    await screen.byAttribute("aria-label", policyLabel)[0]?.click();
    expect(screen.text()).toContain("Page access");

    await screen.rerender(menu("/controls"));
    expect(screen.text()).toContain("Page access");
  });

  test("opens the branch of a page created from the tree once the refetched tree holds it", async () => {
    const policies = root("policies");
    const access = child(policies, "access");
    const created = child(access, "created");
    tree = [policies, access];
    const screen = await renderLive(menu("/"));
    expect(screen.text()).not.toContain("Page access");

    // The route to the new page commits before the tree refetch returns.
    await screen.rerender(menu(`/pages/${created.id}/edit`));
    expect(screen.text()).not.toContain("Page access");

    tree = [policies, access, created];
    await screen.rerender(menu(`/pages/${created.id}/edit`));
    expect(screen.text()).toContain("Page access");
    expect(screen.text()).toContain("Page created");
  });

  test("keeps a space folded on a page that is not in the tree", () => {
    const html = markup("/pages/unknown");
    expect(html).not.toContain("Page first");
  });

  test("shows skeleton rows while the tree loads", () => {
    tree = undefined;
    const html = markup();
    expect(html).toContain(`aria-busy="true" aria-label="${en.sidebar.spacesLoading}"`);
    expect(count(html, "animate-pulse")).toBe(3);
    expect(html).not.toContain(en.sidebar.spacesEmpty);
  });

  test("says the spaces failed to load and retries the tree on request", async () => {
    tree = undefined;
    treeFailed = true;
    const screen = await renderLive(menu("/isms"));
    expect(screen.text()).toContain(en.sidebar.spacesLoadError);
    expect(screen.byAttribute("role", "alert")).toHaveLength(1);
    expect(screen.text()).not.toContain(en.sidebar.spacesEmpty);

    const retry = screen.byText(en.errors.tryAgain);
    expect(retry).not.toBeNull();
    await retry?.click();
    expect(calls).toEqual(["refetch tree"]);
  });

  test("keeps the loaded spaces in view when a refetch fails", () => {
    treeFailed = true;
    const html = markup();
    expect(html).toContain("<span>ISMS</span>");
    expect(html).not.toContain(en.sidebar.spacesLoadError);
  });

  for (const admin of ["MEMBER", "OWNER"] as const) {
    test(`tells an organization ${admin} who sees no space that there is none`, () => {
      role = admin;
      tree = [];
      const html = markup();
      expect(html).toContain(en.sidebar.spacesEmpty);
      expect(count(html, "<li")).toBe(0);
      expect(count(html, "Add a page under")).toBe(0);
    });
  }

  test("hides every plus from a guest and keeps the chevrons", () => {
    role = "GUEST";
    const html = markup();
    expect(count(html, "Add a page under")).toBe(0);
    expect(count(html, `aria-label="Show the pages of `)).toBe(3);
  });

  test("hides the plus of a space the reader may only view, also from an admin", () => {
    role = "ADMIN";
    tree = fullTree().map((page) =>
      page.slug === "company" && page.parentId === null ? { ...page, level: "VIEW" as const } : page
    );
    const html = markup();
    expect(html).not.toContain(addLabel("Company"));
    expect(html).toContain(addLabel("ISMS"));
    expect(html).toContain(expandLabel("Company"));
  });

  test("adds a page under the space's root and opens its editor", async () => {
    const screen = await renderLive(menu("/"));
    await addUnder(screen, "Technology", "Alerting");
    expect(calls).toEqual(["create Alerting under root-technology"]);
    expect(pushed).toEqual(["/pages/new-page/edit"]);
    expect(nameField(screen)).toBeUndefined();
  });

  for (const admin of ["ADMIN", "OWNER"] as const) {
    test(`gives an organization ${admin} a plus to add a space`, () => {
      role = admin;
      const html = markup();
      expect(count(html, `aria-label="${en.sidebar.addSpace}"`)).toBe(1);
    });
  }

  for (const reader of ["MEMBER", "GUEST"] as const) {
    test(`hides the plus to add a space from an organization ${reader}`, () => {
      role = reader;
      expect(markup()).not.toContain(en.sidebar.addSpace);
    });
  }

  test("offers no plus to add a space while the tree loads", () => {
    role = "ADMIN";
    tree = undefined;
    expect(markup()).not.toContain(en.sidebar.addSpace);
  });

  test("adds a space as a root page with a slug free among the roots and opens its editor", async () => {
    role = "ADMIN";
    const screen = await renderLive(menu("/"));
    await screen.byAttribute("aria-label", en.sidebar.addSpace)[0]?.click();
    const field = screen.byAttribute("aria-label", en.sidebar.newSpaceName)[0];
    expect(field).toBeDefined();
    await field?.change("Company");
    await screen.byTag("form")[0]?.submit();
    expect(calls).toEqual(["create Company under null"]);
    expect(pushed).toEqual(["/pages/new-page/edit"]);
    expect(screen.byAttribute("aria-label", en.sidebar.newSpaceName)[0]).toBeUndefined();
  });

  test("lets an admin add the first space when none exists", async () => {
    role = "OWNER";
    tree = [];
    const screen = await renderLive(menu("/"));
    expect(screen.text()).toContain(en.sidebar.spacesEmpty);
    await screen.byAttribute("aria-label", en.sidebar.addSpace)[0]?.click();
    expect(screen.byAttribute("aria-label", en.sidebar.newSpaceName)[0]).toBeDefined();
  });

  test("closes the space field on Escape without a request", async () => {
    role = "ADMIN";
    const screen = await renderLive(menu("/"));
    await screen.byAttribute("aria-label", en.sidebar.addSpace)[0]?.click();
    await screen.byAttribute("aria-label", en.sidebar.newSpaceName)[0]?.keyDown("Escape");
    expect(screen.byAttribute("aria-label", en.sidebar.newSpaceName)[0]).toBeUndefined();
    expect(calls).toEqual([]);
  });
});
