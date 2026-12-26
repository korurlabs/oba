import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { cloneElement, createContext, useContext, type ReactElement, type ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import { SidebarProvider, useSidebar } from "@oba/ui/sky/sidebar";
import en from "@/locales/en.json";

// The user, the chat channels, the router, the access answer and the board
// tree are stand-ins. The menu, its row components, the sky sidebar
// primitives and the messages are real. The tree renders a marker, so a test
// sees whether the menu mounts it.
type Access =
  | { status: "pending" }
  | { status: "open" }
  | { status: "noOrganization" }
  | { status: "closed"; organization: { id: string; name: string } };

interface Channel {
  id: string;
  slug: string;
  purpose: string;
}

let pathname: string;
let params: { boardSlug?: string };
let access: Access;
let channels: Channel[] | undefined;
let meId: string | undefined;
let meRole: string | undefined;

const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualNextNavigation = { ...(await import("next/navigation")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualAccess = { ...(await import("./use-kazan-access")) };
const actualChannels = { ...(await import("@/features/chat/hooks/use-chat-channels")) };
const actualRealtime = { ...(await import("@/features/chat/hooks/use-chat-realtime")) };
const actualRead = { ...(await import("@/features/chat/hooks/use-mark-read")) };
const actualCollapsible = { ...(await import("@oba/ui/components/collapsible")) };
const actualTree = { ...(await import("./sidebar-board-tree")) };
const actualDialog = { ...(await import("@/features/boards/components/create-board-dialog")) };

mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualMe,
  useGetMe: () => ({
    data: {
      data: {
        id: meId,
        defaultOrganizationId: "org-1",
        organizations: meRole ? [{ id: "org-1", name: "Org", role: meRole }] : [],
      },
    },
  }),
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  usePathname: () => pathname,
  // The menu links prefetch on hover through the router, which a test renders without.
  useRouter: () => ({ prefetch: () => undefined, push: () => undefined, replace: () => undefined }),
  Link: ({ href, children, ...rest }: { href: string; children?: ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));
mock.module("next/navigation", () => ({ ...actualNextNavigation, useParams: () => params }));
// The collapsible animates through frames and computed styles the stand-in
// DOM lacks. This one keeps its content on the page and lets the tree say
// whether it is open; a click on a trigger asks for the opposite, as the real one does.
const CollapsibleState = createContext<{ open?: boolean; onOpenChange?: (open: boolean) => void }>(
  {}
);
mock.module("@oba/ui/components/collapsible", () => ({
  ...actualCollapsible,
  Collapsible: ({
    open,
    onOpenChange,
    children,
  }: {
    open?: boolean;
    onOpenChange?: (open: boolean) => void;
    children?: ReactNode;
  }) => <CollapsibleState value={{ open, onOpenChange }}>{children}</CollapsibleState>,
  CollapsibleTrigger: ({ children }: { children: ReactElement<{ onClick?: () => void }> }) => {
    const { open, onOpenChange } = useContext(CollapsibleState);
    return cloneElement(children, { onClick: () => onOpenChange?.(!open) });
  },
  CollapsibleContent: ({ children }: { children?: ReactNode }) => <div>{children}</div>,
}));
mock.module("./use-kazan-access", () => ({ ...actualAccess, useKazanAccess: () => access }));
mock.module("@/features/chat/hooks/use-chat-channels", () => ({
  ...actualChannels,
  useChatChannels: () => ({ data: channels }),
}));
mock.module("@/features/chat/hooks/use-chat-realtime", () => ({
  ...actualRealtime,
  useChatChannelListRealtime: () => undefined,
}));
mock.module("@/features/chat/hooks/use-mark-read", () => ({
  ...actualRead,
  useChatUnread: () => ({ data: undefined }),
}));
mock.module("./sidebar-board-tree", () => ({
  ...actualTree,
  SidebarBoardTree: () => (
    <div data-marker="board-tree" data-shown={String(useContext(CollapsibleState).open)} />
  ),
}));
mock.module("@/features/boards/components/create-board-dialog", () => ({
  ...actualDialog,
  CreateBoardDialog: () => null,
}));

afterAll(() => {
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
  mock.module("next/navigation", () => actualNextNavigation);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@oba/ui/components/collapsible", () => actualCollapsible);
  mock.module("./use-kazan-access", () => actualAccess);
  mock.module("@/features/chat/hooks/use-chat-channels", () => actualChannels);
  mock.module("@/features/chat/hooks/use-chat-realtime", () => actualRealtime);
  mock.module("@/features/chat/hooks/use-mark-read", () => actualRead);
  mock.module("./sidebar-board-tree", () => actualTree);
  mock.module("@/features/boards/components/create-board-dialog", () => actualDialog);
});

const { KazanMenu } = await import("./kazan-menu");

function wrap(children: ReactNode, defaultOpen = true) {
  return (
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <SidebarProvider defaultOpen={defaultOpen}>{children}</SidebarProvider>
    </NextIntlClientProvider>
  );
}

function markup(): string {
  return renderToStaticMarkup(wrap(<KazanMenu />));
}

/** Shows whether the mobile sheet is open, so a test can read what a click did. */
function SheetProbe() {
  const { openMobile, setOpenMobile } = useSidebar();
  return (
    <button data-probe="sheet" data-open={String(openMobile)} onClick={() => setOpenMobile(true)} />
  );
}

/** Shows whether the menu is collapsed to icons. */
function MenuProbe() {
  return <i data-probe="menu" data-state={useSidebar().state} />;
}

const sidebar = en.sidebar;
const channel = (purpose: string, id = purpose): Channel => ({ id, slug: id, purpose });

beforeEach(() => {
  pathname = "/home";
  params = {};
  access = { status: "open" };
  channels = [];
  meId = "me-1";
  meRole = undefined;
});

afterEach(cleanup);

describe("KazanMenu", () => {
  test("lists the Operations rows, then the Work rows, each under its label", () => {
    channels = [channel("DAILY_UPDATES"), channel("PULL_REQUESTS")];
    const html = markup();
    const entries = [
      `>${sidebar.operations}<`,
      `<span>${sidebar.home}</span>`,
      `<span>${sidebar.incidents}</span>`,
      `<span>${sidebar.vulnerabilities}</span>`,
      `<span>${sidebar.expirations}</span>`,
      `<span>${sidebar.drills}</span>`,
      `<span>${sidebar.runbooks}</span>`,
      `<span>${sidebar.playbooks}</span>`,
      `<span>${sidebar.backupRuns}</span>`,
      `<span>${sidebar.compliance}</span>`,
      `>${sidebar.work}<`,
      `<span>${sidebar.tickets}</span>`,
      `<span>${sidebar.dailyUpdates}</span>`,
      `<span>${sidebar.pullRequests}</span>`,
      `<span>${sidebar.boards}</span>`,
    ];
    const positions = entries.map((entry) => html.indexOf(entry));
    expect(positions.every((position) => position > -1)).toBe(true);
    expect([...positions].sort((a, b) => a - b)).toEqual(positions);
  });

  test("draws the two sections as separate labelled groups, with no Navigation label", () => {
    const html = markup();
    expect(html.match(/data-sidebar="group-label"/g)).toHaveLength(2);
    expect(html.match(/data-sidebar="group"/g)).toHaveLength(2);
    expect(html).not.toContain(">Navigation<");
    expect(sidebar).not.toHaveProperty("navigation");
  });

  test("links Field, Incidents, Vulnerabilities, Drills, Runbooks, Playbooks, Backup Runs and Score to their pages", () => {
    const html = markup();
    expect(html).toContain('href="/home"');
    expect(html).toContain(`<span>${sidebar.home}</span>`);
    expect(sidebar.home).toBe("Field");
    expect(html).toContain('href="/incidents"');
    expect(html).toContain('href="/vulnerabilities"');
    expect(html).toContain('href="/drills"');
    expect(html).toContain('href="/runbooks"');
    expect(html).toContain('href="/playbooks"');
    expect(html).toContain('href="/backup-runs"');
    expect(html).toContain('href="/compliance"');
    expect(html).not.toContain("/disaster-recovery");
    expect(html).not.toContain("/disaster-drills");
    expect(html).not.toContain("Chaos");
  });

  test("links Tickets to the tickets assigned to the signed-in user", () => {
    meId = "user-42";
    expect(markup()).toContain('href="/tickets?assigneeIds=user-42"');
  });

  test("has no Download CLI row and no Settings row", () => {
    const html = markup();
    expect(html).not.toContain(sidebar.downloads);
    expect(html).not.toContain("/settings/cli");
    expect(html).not.toContain(`<span>${sidebar.settings}</span>`);
  });

  test("marks the row of the page in view and no other", () => {
    pathname = "/incidents";
    const html = markup();
    expect(html.match(/data-active="true"/g)).toHaveLength(1);
    const active = html.indexOf('data-active="true"');
    expect(html.slice(active, html.indexOf("</a>", active))).toContain(sidebar.incidents);
  });

  test("marks Tickets on its own page although its link carries a query", () => {
    pathname = "/tickets";
    const html = markup();
    const active = html.indexOf('data-active="true"');
    expect(html.slice(active, html.indexOf("</a>", active))).toContain(sidebar.tickets);
  });

  describe("the Compliance group", () => {
    test("holds Score, Requirements and Controls, in the audit chain's order", () => {
      const html = markup();
      expect(sidebar.complianceScore).toBe("Score");
      const entries = [
        new RegExp(`<span>${sidebar.compliance}</span>`),
        new RegExp(`href="/compliance"[^>]*><span>${sidebar.complianceScore}</span>`),
        new RegExp(
          `href="/compliance/requirements"[^>]*><span>${sidebar.complianceRequirements}</span>`
        ),
        new RegExp(`href="/compliance/controls"[^>]*><span>${sidebar.complianceControls}</span>`),
      ];
      const positions = entries.map((entry) => html.search(entry));
      expect(positions.every((position) => position > -1)).toBe(true);
      expect([...positions].sort((a, b) => a - b)).toEqual(positions);
    });

    test.each([
      ["/compliance", "complianceScore"],
      ["/compliance/controls", "complianceControls"],
      ["/compliance/requirements", "complianceRequirements"],
    ] as const)("on %s marks only its child among the children", (path, key) => {
      pathname = path;
      const html = markup();
      const activeChildren = html.match(
        /data-sidebar="menu-sub-button"[^>]*data-active="true"[^>]*><span>[^<]*<\/span>/g
      );
      expect(activeChildren).toHaveLength(1);
      expect(activeChildren?.[0]).toContain(`<span>${sidebar[key]}</span>`);
    });

    for (const role of ["OWNER", "ADMIN", "MEMBER"]) {
      test(`shows for a ${role} of the organization`, () => {
        meRole = role;
        expect(markup()).toContain('href="/compliance"');
      });
    }

    test("is left out for a GUEST, whom the API refuses the compliance score", () => {
      meRole = "GUEST";
      const html = markup();
      expect(html).not.toContain('href="/compliance"');
      expect(html).not.toContain(`<span>${sidebar.compliance}</span>`);
      expect(html).toContain('href="/incidents"');
    });

    test("shows while the role in the organization is not known", () => {
      meRole = undefined;
      expect(markup()).toContain('href="/compliance"');
    });
  });

  describe("the Vulnerabilities row", () => {
    for (const role of ["OWNER", "ADMIN", "MEMBER"]) {
      test(`shows for a ${role} of the organization`, () => {
        meRole = role;
        expect(markup()).toContain('href="/vulnerabilities"');
      });
    }

    test("is left out for a GUEST, whom the API refuses the vulnerabilities", () => {
      meRole = "GUEST";
      const html = markup();
      expect(html).not.toContain('href="/vulnerabilities"');
      expect(html).not.toContain(`<span>${sidebar.vulnerabilities}</span>`);
      expect(html).toContain('href="/incidents"');
    });

    test("shows while the role in the organization is not known", () => {
      meRole = undefined;
      expect(markup()).toContain('href="/vulnerabilities"');
    });
  });

  describe("the Expirations row", () => {
    test("sits right under Vulnerabilities and links to its page", () => {
      const html = markup();
      const vulnerabilities = html.indexOf(`<span>${sidebar.vulnerabilities}</span>`);
      const expirations = html.indexOf(`<span>${sidebar.expirations}</span>`);
      const drills = html.indexOf(`<span>${sidebar.drills}</span>`);
      expect(vulnerabilities).toBeGreaterThan(-1);
      expect(expirations).toBeGreaterThan(vulnerabilities);
      expect(drills).toBeGreaterThan(expirations);
      expect(html).toContain('href="/expirations"');
    });

    test("shows for a GUEST of the organization, as Incidents does", () => {
      meRole = "GUEST";
      const html = markup();
      expect(html).toContain('href="/expirations"');
      expect(html).toContain('href="/incidents"');
    });
  });

  describe("the Drills row", () => {
    for (const role of ["OWNER", "ADMIN", "MEMBER"]) {
      test(`shows for a ${role} of the organization`, () => {
        meRole = role;
        expect(markup()).toContain('href="/drills"');
      });
    }

    test("is left out for a GUEST, who may not see the drill register", () => {
      meRole = "GUEST";
      const html = markup();
      expect(html).not.toContain('href="/drills"');
      expect(html).not.toContain(`<span>${sidebar.drills}</span>`);
      expect(html).toContain('href="/incidents"');
    });

    test("shows while the role in the organization is not known", () => {
      meRole = undefined;
      expect(markup()).toContain('href="/drills"');
    });
  });

  describe("the Runbooks row", () => {
    test("sits right under Drills", () => {
      const html = markup();
      const drills = html.indexOf(`<span>${sidebar.drills}</span>`);
      const runbooks = html.indexOf(`<span>${sidebar.runbooks}</span>`);
      const backups = html.indexOf(`<span>${sidebar.backupRuns}</span>`);
      expect(drills).toBeGreaterThan(-1);
      expect(runbooks).toBeGreaterThan(drills);
      expect(backups).toBeGreaterThan(runbooks);
    });

    for (const role of ["OWNER", "ADMIN", "MEMBER"]) {
      test(`shows for a ${role} of the organization`, () => {
        meRole = role;
        expect(markup()).toContain('href="/runbooks"');
      });
    }

    test("is left out for a GUEST, whom the API refuses the runbooks", () => {
      meRole = "GUEST";
      const html = markup();
      expect(html).not.toContain('href="/runbooks"');
      expect(html).not.toContain(`<span>${sidebar.runbooks}</span>`);
      expect(html).toContain('href="/incidents"');
    });

    test("shows while the role in the organization is not known", () => {
      meRole = undefined;
      expect(markup()).toContain('href="/runbooks"');
    });

    test("is marked on a runbook's own page", () => {
      pathname = "/runbooks/pb-1";
      const html = markup();
      expect(html.match(/data-active="true"/g)).toHaveLength(1);
      const active = html.indexOf('data-active="true"');
      expect(html.slice(active, html.indexOf("</a>", active))).toContain(sidebar.runbooks);
    });
  });

  describe("the Playbooks row", () => {
    test("sits right under Runbooks, so Drills, Runbooks and Playbooks follow each other", () => {
      const html = markup();
      const drills = html.indexOf(`<span>${sidebar.drills}</span>`);
      const runbooks = html.indexOf(`<span>${sidebar.runbooks}</span>`);
      const playbooks = html.indexOf(`<span>${sidebar.playbooks}</span>`);
      const backups = html.indexOf(`<span>${sidebar.backupRuns}</span>`);
      expect(drills).toBeGreaterThan(-1);
      expect(runbooks).toBeGreaterThan(drills);
      expect(playbooks).toBeGreaterThan(runbooks);
      expect(backups).toBeGreaterThan(playbooks);
    });

    for (const role of ["OWNER", "ADMIN", "MEMBER"]) {
      test(`shows for a ${role} of the organization`, () => {
        meRole = role;
        expect(markup()).toContain('href="/playbooks"');
      });
    }

    test("is left out for a GUEST, whom the API refuses the playbooks", () => {
      meRole = "GUEST";
      const html = markup();
      expect(html).not.toContain('href="/playbooks"');
      expect(html).not.toContain(`<span>${sidebar.playbooks}</span>`);
    });

    test("is marked on a playbook's own page", () => {
      pathname = "/playbooks/pb-1";
      const html = markup();
      expect(html.match(/data-active="true"/g)).toHaveLength(1);
      const active = html.indexOf('data-active="true"');
      expect(html.slice(active, html.indexOf("</a>", active))).toContain(sidebar.playbooks);
    });
  });

  describe("the Backup Runs row", () => {
    for (const role of ["OWNER", "ADMIN", "MEMBER"]) {
      test(`shows for a ${role} of the organization`, () => {
        meRole = role;
        expect(markup()).toContain('href="/backup-runs"');
      });
    }

    test("is left out for a GUEST, whom the API refuses the backups", () => {
      meRole = "GUEST";
      const html = markup();
      expect(html).not.toContain('href="/backup-runs"');
      expect(html).not.toContain(`<span>${sidebar.backupRuns}</span>`);
      expect(html).toContain('href="/incidents"');
    });

    test("shows while the role in the organization is not known", () => {
      meRole = undefined;
      expect(markup()).toContain('href="/backup-runs"');
    });
  });

  test("has no Chats row and no voice call bar; chat lives in the Chat app", () => {
    const html = markup();
    expect(html).not.toContain('href="/chats"');
    expect(html).not.toContain("<span>Chats</span>");
    expect(html).not.toContain("voice");
  });

  describe("the Updates and PR rows", () => {
    test("show only once their channel exists", () => {
      channels = [];
      let html = markup();
      expect(html).not.toContain(`<span>${sidebar.dailyUpdates}</span>`);
      expect(html).not.toContain(`<span>${sidebar.pullRequests}</span>`);

      channels = [channel("DAILY_UPDATES")];
      html = markup();
      expect(html).toContain(`<span>${sidebar.dailyUpdates}</span>`);
      expect(html).toContain('href="/daily-updates"');
      expect(html).not.toContain(`<span>${sidebar.pullRequests}</span>`);

      channels = [channel("PULL_REQUESTS")];
      html = markup();
      expect(html).toContain(`<span>${sidebar.pullRequests}</span>`);
      expect(html).toContain('href="/pull-requests"');
      expect(html).not.toContain(`<span>${sidebar.dailyUpdates}</span>`);
    });

    test("stay out while the channel list loads", () => {
      channels = undefined;
      const html = markup();
      expect(html).not.toContain(`<span>${sidebar.dailyUpdates}</span>`);
      expect(html).not.toContain(`<span>${sidebar.pullRequests}</span>`);
    });
  });

  describe("the board tree", () => {
    test("shows with its plus while Kazan is open", () => {
      const html = markup();
      expect(html).toContain('data-marker="board-tree"');
      expect(html).toContain(`title="${sidebar.newBoard}"`);
    });

    test("shows while the access answer is pending", () => {
      access = { status: "pending" };
      expect(markup()).toContain('data-marker="board-tree"');
    });

    for (const shut of [
      { status: "noOrganization" } as const,
      { status: "closed", organization: { id: "org-2", name: "Kalkan only" } } as const,
    ]) {
      test(`is left out, with the plus, when access is ${shut.status}`, () => {
        access = shut;
        const html = markup();
        expect(html).not.toContain('data-marker="board-tree"');
        expect(html).not.toContain(`title="${sidebar.newBoard}"`);
        // The row itself stays, so the menu keeps its shape.
        expect(html).toContain(`<span>${sidebar.boards}</span>`);
      });
    }
  });

  describe("the Boards row of the collapsed menu", () => {
    /** The reader closed the tree before collapsing the menu. */
    function TreeClosed() {
      Object.assign(window, { localStorage: { getItem: () => "false", setItem: () => undefined } });
      return null;
    }

    async function collapsedMenu() {
      const screen = await renderLive(
        wrap(
          <>
            <TreeClosed />
            <MenuProbe />
            <KazanMenu />
          </>,
          false
        )
      );
      const row = () =>
        screen
          .byAttribute("data-sidebar", "menu-button")
          .find((button) => button.text === sidebar.boards);
      const treeOpen = () =>
        screen.byAttribute("data-marker", "board-tree")[0]?.attribute("data-shown") === "true";
      const menu = () => screen.byAttribute("data-probe", "menu")[0]?.attribute("data-state");
      return { row, treeOpen, menu };
    }

    test("widens the menu on a click and shows the tree, also when the reader had closed it", async () => {
      const { row, treeOpen, menu } = await collapsedMenu();
      expect(menu()).toBe("collapsed");
      expect(treeOpen()).toBe(false);
      await row()?.click();
      expect(menu()).toBe("expanded");
      expect(treeOpen()).toBe(true);
    });

    test("is marked while a board is open", async () => {
      const closed = await collapsedMenu();
      expect(closed.row()?.attribute("data-active")).toBe("false");
      await cleanup();
      params = { boardSlug: "platform" };
      const open = await collapsedMenu();
      expect(open.row()?.attribute("data-active")).toBe("true");
      await open.row()?.click();
      // The tree marks the board itself, so the row only takes the colour.
      expect(open.row()?.attribute("data-active")).toBe("false");
      expect(open.row()?.attribute("data-child-active")).toBe("true");
    });
  });

  describe("a click on a row", () => {
    async function clickRow(label: string, href: string): Promise<string | null> {
      const screen = await renderLive(
        wrap(
          <>
            <SheetProbe />
            <KazanMenu />
          </>
        )
      );
      await screen.byAttribute("data-probe", "sheet")[0]?.click();
      expect(screen.byAttribute("data-probe", "sheet")[0]?.attribute("data-open")).toBe("true");
      const link = screen.byAttribute("href", href)[0];
      expect(link?.text).toContain(label);
      await link?.click();
      return screen.byAttribute("data-probe", "sheet")[0]?.attribute("data-open") ?? null;
    }

    test("on Home closes the mobile sheet", async () => {
      expect(await clickRow(sidebar.home, "/home")).toBe("false");
    });

    test("on Tickets closes the mobile sheet", async () => {
      expect(await clickRow(sidebar.tickets, "/tickets?assigneeIds=me-1")).toBe("false");
    });

    test("on a channel row closes the mobile sheet", async () => {
      channels = [channel("DAILY_UPDATES")];
      expect(await clickRow(sidebar.dailyUpdates, "/daily-updates")).toBe("false");
    });
  });
});
