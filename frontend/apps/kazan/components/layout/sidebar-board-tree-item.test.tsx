import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { TooltipProvider } from "@oba/ui/sky/tooltip";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { BoardListWithChildrenResponse } from "@/features/boards/schemas";

// The route, the sidebar state, the board role, the board link and the two
// dialogs are stand-ins. The row, its dot, the menu trigger and the messages
// are real.
let sidebarState: "expanded" | "collapsed";
let closedMobile: number;

const actualNextNavigation = { ...(await import("next/navigation")) };
const actualSidebarContext = { ...(await import("./sidebar-context")) };
const actualBoardRole = { ...(await import("@/features/boards/hooks/use-board-role")) };
const actualBoardPreferences = { ...(await import("@/hooks/use-board-preferences")) };
const actualPrefetchLink = { ...(await import("./hover-prefetch-link")) };
const actualCreateDialog = {
  ...(await import("@/features/boards/components/create-board-dialog")),
};
const actualSettingsDialog = {
  ...(await import("@/features/boards/components/board-settings-dialog")),
};

mock.module("next/navigation", () => ({
  ...actualNextNavigation,
  useParams: () => ({ boardSlug: "other" }),
}));
mock.module("./sidebar-context", () => ({
  ...actualSidebarContext,
  useSidebarContext: () => ({
    state: sidebarState,
    closeMobile: () => {
      closedMobile += 1;
    },
  }),
}));
mock.module("@/features/boards/hooks/use-board-role", () => ({
  ...actualBoardRole,
  useBoardRole: () => ({ canManage: false }),
}));
mock.module("@/hooks/use-board-preferences", () => ({
  ...actualBoardPreferences,
  useBoardHref: () => (board: { slug: string }) => `/boards/${board.slug}`,
}));
mock.module("./hover-prefetch-link", () => ({
  ...actualPrefetchLink,
  HoverPrefetchLink: ({
    href,
    children,
    onClick,
  }: {
    href: string;
    children?: ReactNode;
    onClick?: () => void;
  }) => (
    <a href={href} onClick={onClick}>
      {children}
    </a>
  ),
}));
mock.module("@/features/boards/components/create-board-dialog", () => ({
  ...actualCreateDialog,
  CreateBoardDialog: () => null,
}));
mock.module("@/features/boards/components/board-settings-dialog", () => ({
  ...actualSettingsDialog,
  BoardSettingsDialog: () => null,
}));

afterAll(() => {
  mock.module("next/navigation", () => actualNextNavigation);
  mock.module("./sidebar-context", () => actualSidebarContext);
  mock.module("@/features/boards/hooks/use-board-role", () => actualBoardRole);
  mock.module("@/hooks/use-board-preferences", () => actualBoardPreferences);
  mock.module("./hover-prefetch-link", () => actualPrefetchLink);
  mock.module("@/features/boards/components/create-board-dialog", () => actualCreateDialog);
  mock.module("@/features/boards/components/board-settings-dialog", () => actualSettingsDialog);
});

const { SidebarBoardTreeItem } = await import("./sidebar-board-tree-item");

const t = en.sidebar;

function board(overrides: Partial<BoardListWithChildrenResponse> = {}) {
  return {
    id: "board-1",
    createdAt: "2026-12-01T00:00:00Z",
    name: "Platform",
    prefix: "PLT",
    slug: "platform",
    color: "#123456",
    ...overrides,
  } satisfies BoardListWithChildrenResponse;
}

function wrap(children: ReactNode) {
  return (
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <TooltipProvider>{children}</TooltipProvider>
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  sidebarState = "expanded";
  closedMobile = 0;
});

afterEach(cleanup);

describe("SidebarBoardTreeItem", () => {
  test("marks the row with a round dot in the board's colour", () => {
    const custom = renderToStaticMarkup(wrap(<SidebarBoardTreeItem board={board()} />));
    expect(custom).toMatch(/class="[^"]*rounded-full[^"]*" style="background-color:#123456"/);

    const palette = renderToStaticMarkup(
      wrap(<SidebarBoardTreeItem board={board({ color: "#C084FC" })} />)
    );
    expect(palette).toMatch(/class="[^"]*rounded-full[^"]*bg-purple-400/);
  });

  test("shows the pin instead of the dot on a pinned board", () => {
    const html = renderToStaticMarkup(wrap(<SidebarBoardTreeItem board={board()} isPinned />));
    expect(html).toContain("lucide-pin");
    expect(html).not.toContain("rounded-full");
  });

  test("puts the chevron at the row's end, between the name and the actions", () => {
    const html = renderToStaticMarkup(
      wrap(<SidebarBoardTreeItem board={board()} hasVisibleChildren />)
    );
    const name = html.indexOf(">Platform<");
    const chevron = html.indexOf(`aria-label="${t.expandBoard.replace("{name}", "Platform")}"`);
    const actions = html.indexOf(`aria-label="${t.boardActions.replace("{name}", "Platform")}"`);
    expect(name).toBeGreaterThan(-1);
    expect(chevron).toBeGreaterThan(name);
    expect(actions).toBeGreaterThan(chevron);
  });

  test("shows no chevron on a row without children", () => {
    const html = renderToStaticMarkup(wrap(<SidebarBoardTreeItem board={board()} />));
    expect(html).not.toContain(t.expandBoard.replace("{name}", "Platform"));
    expect(html).not.toContain("lucide-chevron-right");
  });

  test("the chevron opens and closes the children without opening the board", async () => {
    const toggled: string[] = [];
    const expandedByRow: string[] = [];
    const row = (isExpanded: boolean) =>
      wrap(
        <SidebarBoardTreeItem
          board={board()}
          hasVisibleChildren
          isExpanded={isExpanded}
          onToggleExpand={(id) => toggled.push(id)}
          onExpand={(id) => expandedByRow.push(id)}
        />
      );
    const screen = await renderLive(row(false));

    const expand = screen.byAttribute("aria-label", t.expandBoard.replace("{name}", "Platform"));
    expect(expand).toHaveLength(1);
    expect(expand[0]?.attribute("aria-expanded")).toBe("false");
    await expand[0]?.click();

    expect(toggled).toEqual(["board-1"]);
    expect(expandedByRow).toEqual([]);
    expect(closedMobile).toBe(0);

    await screen.rerender(row(true));
    const collapse = screen.byAttribute(
      "aria-label",
      t.collapseBoard.replace("{name}", "Platform")
    );
    expect(collapse[0]?.attribute("aria-expanded")).toBe("true");
  });

  test("hides the actions button until the row is hovered or focused, except on touch", () => {
    const html = renderToStaticMarkup(wrap(<SidebarBoardTreeItem board={board()} />));
    const actions = html.match(/<button[^>]*aria-label="Actions for Platform"[^>]*>/)?.[0] ?? "";
    expect(actions).toContain("opacity-0");
    expect(actions).toContain("group-hover/row:opacity-100");
    expect(actions).toContain("data-[state=open]:opacity-100");
    expect(actions).toContain("[@media(hover:none)]:opacity-100");
  });

  test("shows only the board's colour dot in the collapsed rail", () => {
    sidebarState = "collapsed";
    const html = renderToStaticMarkup(
      wrap(<SidebarBoardTreeItem board={board({ name: "platform", color: "#FBBF24" })} />)
    );
    expect(html).toContain("size-2 shrink-0 rounded-full bg-amber-400");
    expect(html).not.toMatch(/>P</);
    expect(html).not.toContain("lucide-square-kanban");
  });
});
