import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { TooltipProvider } from "@oba/ui/sky/tooltip";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { BoardListWithChildrenResponse } from "@/features/boards/schemas";

// The route, the sidebar context, the board role, the board link and the two
// dialogs are stand-ins. The row, the menu trigger and the messages
// are real.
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
  closedMobile = 0;
});

afterEach(cleanup);

describe("SidebarBoardTreeItem", () => {
  test("shows the board's whole name and marks the board in view", () => {
    const name = "A board with a name that needs more than one line of the menu";
    const html = renderToStaticMarkup(wrap(<SidebarBoardTreeItem board={board({ name })} />));
    expect(html).toContain(name);
    expect(html).not.toContain("truncate");
    expect(html).toContain('data-active="false"');
    const inView = renderToStaticMarkup(
      wrap(<SidebarBoardTreeItem board={board({ slug: "other" })} />)
    );
    expect(inView).toContain('data-active="true"');
  });

  test("puts the chevron at the row's end, after the name and the actions", () => {
    const html = renderToStaticMarkup(
      wrap(<SidebarBoardTreeItem board={board()} hasVisibleChildren />)
    );
    const name = html.indexOf(">Platform<");
    const chevron = html.indexOf(`aria-label="${t.expandBoard.replace("{name}", "Platform")}"`);
    const actions = html.indexOf(`aria-label="${t.boardActions.replace("{name}", "Platform")}"`);
    expect(name).toBeGreaterThan(-1);
    expect(actions).toBeGreaterThan(name);
    expect(chevron).toBeGreaterThan(actions);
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
});
