import { afterAll, afterEach, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { createContext, useContext, type ReactElement, type ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import appMessages from "@/locales/en.json";

import type { MachineResponse } from "../schemas";

// The viewer and the machine mutations are replaced. The row menu and the
// dialogs are Radix portals that need a browser, so their parts render in
// place: the markup lists every entry the menu offers, a menu entry is pressed
// through its onSelect, and a dialog's content shows only while it is open.
// The actions and the confirm dialog themselves are real.
let viewer = { id: "user-ada", admin: false };
/** What retiring does; a test swaps in an action that runs until the test settles it. */
let retireMachine: () => Promise<unknown> = async () => ({});
/** What rotating answers, and how often the rotation was reset, which drops the token it holds. */
let rotateMachineToken: () => Promise<unknown> = async () => ({});
let rotateResets = 0;
const DialogState = createContext<{ open: boolean; set: (open: boolean) => void }>({
  open: false,
  set: () => undefined,
});

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualIdentity = { ...(await import("@/lib/identity/identity-context")) };
const actualHooks = { ...(await import("../hooks/use-machines")) };
const actualMenu = { ...(await import("@oba/ui/sky/dropdown-menu")) };
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const mutation = () => ({ isPending: false, mutateAsync: async () => ({}) });
mock.module("@/lib/identity/identity-context", () => ({
  ...actualIdentity,
  useIdentity: () => ({
    me: { id: viewer.id },
    organization: { organizationId: "org-1", name: "Acme", role: "MEMBER" },
    switchOrganization: () => undefined,
    can: () => viewer.admin,
  }),
}));
mock.module("../hooks/use-machines", () => ({
  ...actualHooks,
  useRotateMachineToken: () => ({
    isPending: false,
    mutateAsync: () => rotateMachineToken(),
    reset: () => {
      rotateResets += 1;
    },
  }),
  useRevokeMachineToken: mutation,
  useRetireMachine: () => ({ isPending: false, mutateAsync: () => retireMachine() }),
}));
mock.module("@oba/ui/sky/dropdown-menu", () => ({
  ...actualMenu,
  DropdownMenu: ({ children }: { children: ReactNode }) => <div data-menu="">{children}</div>,
  DropdownMenuTrigger: ({ children }: { children: ReactNode }) => <>{children}</>,
  DropdownMenuContent: ({ children }: { children: ReactNode }) => <ul>{children}</ul>,
  DropdownMenuSeparator: () => <hr />,
  DropdownMenuItem: ({
    children,
    variant,
    onSelect,
  }: {
    children: ReactNode;
    variant?: string;
    onSelect?: () => void;
  }) => (
    <li data-variant={variant} onClick={() => onSelect?.()}>
      {children}
    </li>
  ),
}));
mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: ({
    open,
    onOpenChange,
    children,
  }: {
    open: boolean;
    onOpenChange: (open: boolean) => void;
    children: ReactNode;
  }) => <DialogState.Provider value={{ open, set: onOpenChange }}>{children}</DialogState.Provider>,
  DialogTrigger: ({ children }: { children: ReactNode }) => <>{children}</>,
  // The content's X closes the dialog even while its action runs, as Escape does.
  DialogContent: ({ children }: { children: ReactNode }) => {
    const { open, set } = useContext(DialogState);
    return open ? (
      <div>
        {children}
        <button onClick={() => set(false)}>Close</button>
      </div>
    ) : null;
  },
  DialogHeader: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DialogFooter: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children: ReactNode }) => <div>{children}</div>,
}));
afterAll(() => {
  mock.module("@/lib/identity/identity-context", () => actualIdentity);
  mock.module("../hooks/use-machines", () => actualHooks);
  mock.module("@oba/ui/sky/dropdown-menu", () => actualMenu);
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
});
afterEach(async () => {
  await cleanup();
  retireMachine = async () => ({});
  rotateMachineToken = async () => ({});
  rotateResets = 0;
});

const { MachineActions } = await import("./machine-actions");
const { MachinesTable } = await import("./machines-table");

const messages = { ...sharedMessages, ...appMessages };

/** The node inside the app's real English messages, as its provider gives them. */
function intl(node: ReactElement): ReactElement {
  return (
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

const NOW = Date.parse("2026-10-23T12:25:00Z");

function machine(overrides: Partial<MachineResponse> = {}): MachineResponse {
  return {
    id: "m-1",
    userId: "user-ada",
    userDisplayName: "Ada Lovelace",
    machineName: "ada-laptop",
    claudeCodeVersion: "2.1.0",
    account: {
      id: "acc-1",
      provider: "CLAUDE",
      accountEmail: "ada@example.com",
      accountOrganizationName: "Acme",
      billingType: "stripe_subscription",
      seatTier: null,
    },
    status: "ACTIVE",
    lastSeenAt: "2026-10-23T12:20:00Z",
    token: {
      id: "t-1",
      tokenPrefix: "kyt_abcdefgh",
      createdAt: "2026-10-01T09:00:00Z",
      expiresAt: "2027-10-01T09:00:00Z",
    },
    usage: {
      state: "KNOWN",
      capturedAt: "2026-10-23T12:21:00Z",
      reportedByMachineId: "m-1",
      reportedByMachineName: "ada-laptop",
      sharedWith: [],
      fiveHour: null,
      sevenDay: { usedPercentage: 47, resetsAt: "2026-10-26T09:00:00Z", reset: false },
    },
    sessionCount: 12,
    createdAt: "2026-10-01T09:00:00Z",
    ...overrides,
  };
}

/** The menu entries in order, as "label" or "label (destructive)". */
function menuEntries(html: string): string[] {
  return [...html.matchAll(/<li data-variant="(\w+)">(?:<svg[\s\S]*?<\/svg>)?([^<]*)<\/li>/g)].map(
    ([, variant, label]) => (variant === "destructive" ? `${label} (destructive)` : `${label}`)
  );
}

function renderMenu(subject: MachineResponse = machine()): string {
  return renderToStaticMarkup(intl(<MachineActions machine={subject} layout="menu" />));
}

describe("MachineActions as a row menu", () => {
  test("puts the three actions behind one labelled icon button, Revoke and Retire destructive", () => {
    viewer = { id: "user-ada", admin: false };
    const html = renderMenu();
    expect(html).toContain('<span class="sr-only">Actions for ada-laptop</span>');
    expect(html.match(/<button/g)).toHaveLength(1);
    expect(menuEntries(html)).toEqual([
      "Rotate token",
      "Revoke token (destructive)",
      "Retire (destructive)",
    ]);
    expect(html).toContain("<hr/>");
  });

  test("offers an admin who is not the machine's user no rotation", () => {
    viewer = { id: "user-admin", admin: true };
    expect(menuEntries(renderMenu())).toEqual([
      "Revoke token (destructive)",
      "Retire (destructive)",
    ]);
    expect(renderMenu()).not.toContain("<hr/>");
  });

  test("offers New token, not Revoke, when the machine has no live token", () => {
    viewer = { id: "user-ada", admin: false };
    expect(menuEntries(renderMenu(machine({ token: null })))).toEqual([
      "New token",
      "Retire (destructive)",
    ]);
  });

  test("renders nothing for a viewer who may take no action", () => {
    viewer = { id: "user-other", admin: false };
    expect(renderMenu()).toBe("");
    viewer = { id: "user-ada", admin: false };
    expect(renderMenu(machine({ status: "RETIRED" }))).toBe("");
  });

  /** The machine's page shows its three actions as buttons, not folded into a row menu. */
  test("keeps one button per action on the machine's page", () => {
    viewer = { id: "user-ada", admin: false };
    const html = renderToStaticMarkup(intl(<MachineActions machine={machine()} />));
    expect(html).not.toContain("data-menu");
    expect(html).toContain("Rotate token");
    expect(html).toContain("Revoke token");
    expect(html).toContain("Retire");
    expect(html.match(/<button/g)).toHaveLength(3);
  });
});

describe("MachineActions confirmations from the row menu", () => {
  const REVOKE_TITLE = "Revoke the token of ada-laptop";
  const RETIRE_TITLE = "Retire ada-laptop";

  function row(subject: MachineResponse) {
    return intl(<MachineActions machine={subject} layout="menu" />);
  }

  /** A dialog button, apart from the menu entry that carries the same label. */
  function button(screen: Screen, label: string) {
    return screen.byTag("button").find((handle) => handle.text === label);
  }

  test("does not reopen a confirmation by itself once a refresh offers its action again", async () => {
    viewer = { id: "user-ada", admin: false };
    const screen = await renderLive(row(machine()));
    await screen.byText("Revoke token")?.click();
    expect(screen.byText(REVOKE_TITLE)).not.toBeNull();

    // The token was revoked elsewhere, so the refreshed row offers no Revoke.
    await screen.rerender(row(machine({ token: null })));
    expect(screen.byText(REVOKE_TITLE)).toBeNull();

    // A new token brings Revoke back, and its confirmation stays closed.
    await screen.rerender(row(machine()));
    expect(screen.byText("Revoke token")).not.toBeNull();
    expect(screen.byText(REVOKE_TITLE)).toBeNull();
  });

  test("does not reopen it either after the row offered no action at all for a while", async () => {
    viewer = { id: "user-ada", admin: false };
    const screen = await renderLive(row(machine()));
    await screen.byText("Retire")?.click();
    expect(screen.byText(RETIRE_TITLE)).not.toBeNull();

    // Retired elsewhere, the row offers nothing; registered again, it is active.
    await screen.rerender(row(machine({ status: "RETIRED" })));
    expect(screen.text()).toBe("");
    await screen.rerender(row(machine()));
    expect(screen.byText("Retire")).not.toBeNull();
    expect(screen.byText(RETIRE_TITLE)).toBeNull();
  });

  test("shows a rotated token once, keeps no copy in the rotation and clears it on close", async () => {
    viewer = { id: "user-ada", admin: false };
    rotateMachineToken = async () => ({ success: true, data: { token: "kyt_rotated" } });
    const screen = await renderLive(row(machine()));
    await screen.byText("Rotate token")?.click();
    await button(screen, "Rotate")?.click();
    await screen.settle();

    expect(screen.byText("Machine token for ada-laptop")).not.toBeNull();
    expect(screen.text().split("kyt_rotated")).toHaveLength(2);
    expect(rotateResets).toBe(1);

    await button(screen, "I stored the token")?.click();
    expect(screen.byText("Machine token for ada-laptop")).toBeNull();
    expect(screen.text()).not.toContain("kyt_rotated");
  });

  test("leaves the confirmation open now when an earlier one finishes after it was closed", async () => {
    viewer = { id: "user-ada", admin: false };
    let finishRetire: () => void = () => undefined;
    retireMachine = () =>
      new Promise<void>((resolve) => {
        finishRetire = resolve;
      });
    const screen = await renderLive(row(machine()));

    await screen.byText("Retire")?.click();
    await button(screen, "Retire")?.click();
    expect(button(screen, "Retire")?.disabled).toBe(true);
    await button(screen, "Close")?.click();
    expect(screen.byText(RETIRE_TITLE)).toBeNull();

    await screen.byText("Revoke token")?.click();
    expect(screen.byText(REVOKE_TITLE)).not.toBeNull();

    await screen.act(() => finishRetire());
    expect(screen.byText(REVOKE_TITLE)).not.toBeNull();
  });
});

describe("MachinesTable", () => {
  /** The table keeps its columns in order and shows plan and usage as text, never raw values. */
  test("shows version under the name, one account column and a compact usage cell", async () => {
    viewer = { id: "user-ada", admin: false };
    const html = renderToStaticMarkup(intl(<MachinesTable machines={[machine()]} now={NOW} />));
    const screen = await renderLive(intl(<MachinesTable machines={[machine()]} now={NOW} />));
    expect(screen.byTag("th").map((header) => header.text)).toEqual([
      "Machine",
      "Owner",
      "Claude account",
      "Claude limits used",
      "Last data received",
      "Sessions",
      "Health",
      "Actions",
    ]);
    expect(html).toContain("Claude Code 2.1.0");
    expect(html).toContain('title="ada@example.com"');
    expect(html).toContain('title="Acme · Subscription"');
    expect(html).not.toContain("stripe_subscription");
    expect(html).toContain(">5h<");
    expect(html).toContain(">Week<");
    expect(html).toContain(">47%<");
    expect(html).toContain("Weekly usage");
    expect(html).toContain("5-hour not reported");
    expect(html).not.toContain("resets");
    expect(html).toContain("Actions for ada-laptop");
  });

  /** The owner and the Claude account open their own pages. */
  test("links the owner to their sessions and the account to its page", () => {
    viewer = { id: "user-ada", admin: false };
    const html = renderToStaticMarkup(intl(<MachinesTable machines={[machine()]} now={NOW} />));
    expect(html).toMatch(/href="\/\?userId=[^"]+"/);
    expect(html).toMatch(/href="\/accounts\/[^"]+"/);
  });

  /** A machine that sent data has no login when its account is missing, which is not the same as no data. */
  test("says no Claude login was reported for a machine with data but no account", () => {
    viewer = { id: "user-ada", admin: false };
    const html = renderToStaticMarkup(
      intl(
        <MachinesTable machines={[machine({ account: null, claudeCodeVersion: null })]} now={NOW} />
      )
    );
    expect(html).toContain("No Claude login reported");
    expect(html).not.toContain("Claude Code 2.1.0");
  });

  /** An account's page leaves out the account and usage columns it already shows. */
  test("leaves out the hidden columns", () => {
    viewer = { id: "user-ada", admin: false };
    const html = renderToStaticMarkup(
      intl(<MachinesTable machines={[machine()]} now={NOW} hide={["account", "usage"]} />)
    );
    expect(html).not.toContain("Claude account");
    expect(html).not.toContain("Claude limits used");
    expect(html).toContain("Health");
  });
});
