import { afterAll, afterEach, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { NuqsTestingAdapter } from "nuqs/adapters/testing";
import { createContext, useContext, type ReactElement, type ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import appMessages from "@/locales/en.json";
import { SkillsApiError } from "@/lib/api/errors";
import { hasRole, type OrganizationRole } from "@/lib/identity/schemas";

import type { ApiResponse } from "@/types/api";
import type { MachineAgent, MachineCreatedResponse, MachineResponse } from "../schemas";

// The viewer, the machine queries and mutations are replaced. The agent list
// answers only an OWNER or ADMIN, and only when its caller enables it, as the
// real query runs only then; `agentReads` records each render's choice. The
// row menu and the dialogs are Radix portals that need a browser, so their
// parts render in place: a dialog's content shows only while it is open, and
// its trigger opens it. The page, the table, the actions, the register dialog
// and the key reveal themselves are real. The machine list answers with
// `listed` at each render, so drawing the page again after changing `listed`
// is a reload of the list.
let role: OrganizationRole = "MEMBER";
type AgentsState = {
  data: ApiResponse<MachineAgent[]> | undefined;
  error: unknown;
};
let agents: AgentsState = { data: undefined, error: null };
let agentReads: boolean[] = [];
/** What registering answers; by default a request that never answers. */
let createMachine: (data: unknown) => Promise<ApiResponse<MachineCreatedResponse>> = () =>
  new Promise(() => undefined);
/** How often a register dialog reset its mutation, which drops the key the mutation holds. */
let creationResets = 0;
let listed: MachineResponse[] = [];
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
const actualSessions = { ...(await import("@/features/sessions/hooks/use-sessions")) };
const mutation = () => ({ isPending: false, mutateAsync: async () => ({}) });
const refetch = async () => undefined;
mock.module("@/lib/identity/identity-context", () => ({
  ...actualIdentity,
  useIdentity: () => ({
    me: { id: "user-admin" },
    organization: { organizationId: "org-1", name: "Acme", role },
    switchOrganization: () => undefined,
    can: (required: OrganizationRole) => hasRole(role, required),
  }),
}));
mock.module("../hooks/use-machines", () => ({
  ...actualHooks,
  useMachines: () => ({ data: { success: true, data: listed }, error: null, refetch }),
  useMachine: () => ({ data: { success: true, data: listed[0] }, error: null, refetch }),
  useAgents: (options: { enabled?: boolean } = {}) => {
    const read = (options.enabled ?? true) && hasRole(role, "ADMIN");
    agentReads.push(read);
    return read ? { ...agents, refetch } : { data: undefined, error: null, refetch };
  },
  useCreateMachine: () => ({
    isPending: false,
    mutateAsync: (data: unknown) => createMachine(data),
    reset: () => {
      creationResets += 1;
    },
  }),
  useRotateMachineToken: mutation,
  useRevokeMachineToken: mutation,
  useRetireMachine: mutation,
}));
mock.module("@oba/ui/sky/dropdown-menu", () => ({
  ...actualMenu,
  DropdownMenu: ({ children }: { children: ReactNode }) => <div data-menu="">{children}</div>,
  DropdownMenuTrigger: ({ children }: { children: ReactNode }) => <>{children}</>,
  DropdownMenuContent: ({ children }: { children: ReactNode }) => <ul>{children}</ul>,
  DropdownMenuSeparator: () => <hr />,
  DropdownMenuItem: ({ children, variant }: { children: ReactNode; variant?: string }) => (
    <li data-variant={variant}>{children}</li>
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
  DialogTrigger: ({ children }: { children: ReactNode }) => {
    const { set } = useContext(DialogState);
    return (
      <span data-trigger="" onClick={() => set(true)}>
        {children}
      </span>
    );
  },
  DialogContent: ({ children }: { children: ReactNode }) => {
    const { open } = useContext(DialogState);
    return open ? <div>{children}</div> : null;
  },
  DialogHeader: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DialogFooter: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children: ReactNode }) => <div>{children}</div>,
}));
// The machine page lists the machine's newest sessions; they stay loading here.
mock.module("@/features/sessions/hooks/use-sessions", () => ({
  ...actualSessions,
  useSessions: () => ({ data: undefined, error: null, refetch }),
}));
afterAll(() => {
  mock.module("@/features/sessions/hooks/use-sessions", () => actualSessions);
  mock.module("@/lib/identity/identity-context", () => actualIdentity);
  mock.module("../hooks/use-machines", () => actualHooks);
  mock.module("@oba/ui/sky/dropdown-menu", () => actualMenu);
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
});
afterEach(async () => {
  await cleanup();
  role = "MEMBER";
  agents = { data: undefined, error: null };
  agentReads = [];
  createMachine = () => new Promise(() => undefined);
  creationResets = 0;
  listed = [];
});

const { MachinesPage } = await import("./machines-page");
const { MachineDetail } = await import("./machine-detail");
const { NewCloudKeyDialog } = await import("./new-cloud-key-dialog");

const messages = { ...sharedMessages, ...appMessages };

/** The node inside the app's real English messages, as its provider gives them. */
function intl(node: ReactElement): ReactElement {
  return (
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

const AGENT: MachineAgent = { id: "user-agent", name: "Pentest agent", status: "ACTIVE" };
const ADMINS: OrganizationRole[] = ["ADMIN", "OWNER"];

function machine(overrides: Partial<MachineResponse> = {}): MachineResponse {
  return {
    id: "m-1",
    userId: "user-ada",
    userDisplayName: "Ada Lovelace",
    userKind: "HUMAN",
    machineName: "ada-laptop",
    claudeCodeVersion: "2.1.0",
    account: null,
    status: "ACTIVE",
    lastSeenAt: null,
    token: {
      id: "t-1",
      tokenPrefix: "kyt_abcdefgh",
      createdAt: "2026-10-01T09:00:00Z",
      expiresAt: "2027-10-01T09:00:00Z",
    },
    usage: null,
    sessionCount: 3,
    createdAt: "2026-10-01T09:00:00Z",
    ...overrides,
  };
}

/** The agent's machine, as the machine list sends it. */
const CLOUD_KEY = machine({
  id: "m-2",
  userId: AGENT.id,
  userDisplayName: AGENT.name,
  userKind: "AGENT",
  machineName: "cloud",
});

/** The agent's machine as an older API sends it, without its user's kind. */
const KINDLESS_CLOUD_KEY: MachineResponse = { ...CLOUD_KEY, userKind: undefined };

function viewAs(viewer: OrganizationRole) {
  role = viewer;
  agents = { data: { success: true, data: [AGENT] }, error: null };
}

function page() {
  return intl(
    <NuqsTestingAdapter>
      <MachinesPage />
    </NuqsTestingAdapter>
  );
}

function renderPage(): string {
  return renderToStaticMarkup(page());
}

/** The dialog triggers that carry this label, the toolbar's first. */
function triggers(screen: Screen, label: string) {
  return screen.byAttribute("data-trigger", "").filter((handle) => handle.text === label);
}

/** What registering answers for a machine: the machine, without its token, and the plaintext. */
function created(subject: MachineResponse): ApiResponse<MachineCreatedResponse> {
  return { success: true, data: { machine: { ...subject, token: null }, token: "kyt_plaintext" } };
}

/** The menu entries of one row in order, as "label" or "label (destructive)". */
function menuEntries(html: string): string[] {
  return [...html.matchAll(/<li data-variant="(\w+)">(?:<svg[\s\S]*?<\/svg>)?([^<]*)<\/li>/g)].map(
    ([, variant, label]) => (variant === "destructive" ? `${label} (destructive)` : `${label}`)
  );
}

describe("an agent's machine", () => {
  test.each(ADMINS)("is the agent's cloud key in the list for an %s", (viewer) => {
    viewAs(viewer);
    listed = [CLOUD_KEY, machine()];
    const html = renderPage();
    expect(html).toContain("Cloud key · Claude Code 2.1.0");
    expect(html).toContain('href="/runs?agentUserId=user-agent">Pentest agent</a>');
    expect(html).toContain(">Agent</span>");
    // A person's machine beside it stays a machine.
    expect(html.match(/Cloud key ·/g)).toHaveLength(1);
    expect(html).toContain("Ada Lovelace");
  });

  /** The detail page names an agent's machine as the agent's cloud key, not a person's machine. */
  test("is the agent's cloud key on its own page", () => {
    viewAs("ADMIN");
    listed = [CLOUD_KEY];
    const html = renderToStaticMarkup(intl(<MachineDetail machineId="m-2" />));
    expect(html).toContain("Cloud key of the agent");
    expect(html).toContain("Pentest agent");
    expect(html).not.toContain("Machine of");
    expect(html).toContain(">Key<");
  });

  test("is the agent's cloud key for a member too, with no rotate and no register", () => {
    viewAs("MEMBER");
    listed = [CLOUD_KEY, machine()];
    const html = renderPage();
    expect(html).toContain("Cloud key · Claude Code 2.1.0");
    expect(html).toContain('href="/runs?agentUserId=user-agent">Pentest agent</a>');
    expect(html).toContain(">Agent</span>");
    expect(html.match(/Cloud key ·/g)).toHaveLength(1);
    expect(html).not.toContain("New cloud key");
    expect(menuEntries(html)).toEqual([]);
  });

  /** A member sees an agent's cloud key on its page but gets no rotate or revoke action on it. */
  test("is the agent's cloud key on its own page for a member, with no action", () => {
    viewAs("MEMBER");
    listed = [CLOUD_KEY];
    const html = renderToStaticMarkup(intl(<MachineDetail machineId="m-2" />));
    expect(html).toContain("Cloud key of the agent");
    expect(html).toContain("Pentest agent");
    expect(html).not.toContain("Rotate key");
    expect(html).not.toContain("Revoke key");
  });

  test("is named by the machine, so the list reads no agents and warns of no failure", () => {
    viewAs("ADMIN");
    agents = { data: undefined, error: new Error("Network Error") };
    listed = [CLOUD_KEY, machine()];
    const html = renderPage();
    expect(html).toContain("Cloud key · Claude Code 2.1.0");
    expect(html).toContain('href="/runs?agentUserId=user-agent">Pentest agent</a>');
    expect(html).not.toContain("could not be loaded");
    expect(agentReads).toContain(false);
    expect(agentReads).not.toContain(true);
  });
});

describe("a person's machine", () => {
  /** A person's machine never reads as a cloud key, in the list or on its page, for any role. */
  test.each(["MEMBER", ...ADMINS] as OrganizationRole[])(
    "is never a cloud key for an %s",
    (viewer) => {
      viewAs(viewer);
      listed = [machine()];
      const html = renderPage();
      expect(html).not.toContain("Cloud key ·");
      expect(html).not.toContain(">Agent</span>");
      expect(html).toContain("Ada Lovelace");
      expect(renderToStaticMarkup(intl(<MachineDetail machineId="m-1" />))).toContain("Machine of");
    }
  );
});

describe("a machine from an API that leaves out its user's kind", () => {
  test.each(ADMINS)("is a cloud key for an %s through the agent list", (viewer) => {
    viewAs(viewer);
    listed = [KINDLESS_CLOUD_KEY];
    const html = renderPage();
    expect(agentReads).toContain(true);
    expect(html).toContain("Cloud key · Claude Code 2.1.0");
    expect(html).toContain('href="/runs?agentUserId=user-agent">Pentest agent</a>');
    expect(menuEntries(html)).toEqual([
      "Rotate key",
      "Revoke key (destructive)",
      "Retire (destructive)",
    ]);
  });

  test("stays a machine for a member, whom the agent list does not answer", () => {
    viewAs("MEMBER");
    listed = [KINDLESS_CLOUD_KEY];
    const html = renderPage();
    expect(html).not.toContain("Cloud key");
    expect(html).toContain("Pentest agent");
    expect(menuEntries(html)).toEqual([]);
  });
});

describe("register and rotate a cloud key", () => {
  test.each(ADMINS)("an %s gets the register button and rotates the key", (viewer) => {
    viewAs(viewer);
    listed = [CLOUD_KEY];
    const html = renderPage();
    expect(html).toContain("New cloud key");
    expect(menuEntries(html)).toEqual([
      "Rotate key",
      "Revoke key (destructive)",
      "Retire (destructive)",
    ]);
  });

  /** Only admins register or change a cloud key: a member gets no button, action or dialog. */
  test("a member gets neither the register button nor any action on the key", () => {
    viewAs("MEMBER");
    listed = [CLOUD_KEY];
    const html = renderPage();
    expect(html).not.toContain("New cloud key");
    expect(html).toContain("New machine");
    expect(menuEntries(html)).toEqual([]);
    expect(renderToStaticMarkup(intl(<NewCloudKeyDialog onCreated={() => undefined} />))).toBe("");
  });

  test("an admin still does not rotate a person's machine", () => {
    viewAs("ADMIN");
    listed = [machine()];
    expect(menuEntries(renderPage())).toEqual([
      "Revoke token (destructive)",
      "Retire (destructive)",
    ]);
  });

  test("registering sends the chosen agent and shows the key once, without the personal command", async () => {
    viewAs("ADMIN");
    listed = [machine()];
    const sent: unknown[] = [];
    createMachine = async (data: unknown) => {
      sent.push(data);
      return created(CLOUD_KEY);
    };
    const screen = await renderLive(page());
    await triggers(screen, "New cloud key")[0]?.click();
    await screen.byTag("select")[0]?.change(AGENT.id);
    await screen.byTag("input")[0]?.change(" cloud ");
    await screen.byTag("form")[0]?.submit();

    expect(sent).toEqual([{ machineName: "cloud", userId: AGENT.id }]);
    expect(screen.byText("Cloud key for Pentest agent")).not.toBeNull();
    expect(screen.text().split("kyt_plaintext")).toHaveLength(2);
    expect(screen.text()).not.toContain("kagi secrets set");
    expect(screen.byText("I stored the key")).not.toBeNull();
    expect(creationResets).toBe(1);
  });

  /** A cloud key is never registered for a disabled agent: the select offers active ones only. */
  test("the agent select offers only active agents", async () => {
    viewAs("OWNER");
    agents = {
      data: {
        success: true,
        data: [AGENT, { id: "user-old", name: "Retired agent", status: "DISABLED" }],
      },
      error: null,
    };
    const screen = await renderLive(intl(<NewCloudKeyDialog onCreated={() => undefined} />));
    await screen.byAttribute("data-trigger", "")[0]?.click();
    const options = screen.byTag("option").map((option) => option.text);
    expect(options).toEqual(["Choose an agent", "Pentest agent"]);
  });
});

describe("cloud key error states", () => {
  test("without the user's kind, the list says when the agents could not be loaded and shows the keys as machines", () => {
    role = "ADMIN";
    agents = { data: undefined, error: new Error("Network Error") };
    listed = [KINDLESS_CLOUD_KEY];
    const html = renderPage();
    expect(html).toContain(
      "The agents could not be loaded, so their cloud keys show as machines: Network Error"
    );
    expect(html).toContain('role="status"');
    expect(html).not.toContain("Cloud key ·");
  });

  /** The key's page says why a cloud key shows as a machine when the agents could not be loaded. */
  test("the key's page says so too", () => {
    role = "ADMIN";
    agents = { data: undefined, error: new Error("Network Error") };
    listed = [KINDLESS_CLOUD_KEY];
    const html = renderToStaticMarkup(intl(<MachineDetail machineId="m-2" />));
    expect(html).toContain(
      "The agents could not be loaded, so a cloud key shows as a machine: Network Error"
    );
    expect(html).toContain("Machine of");
  });

  /** The register dialog shows the load failure and disables the agent select. */
  test("the register dialog shows why the agents could not be loaded", async () => {
    role = "ADMIN";
    agents = { data: undefined, error: new Error("Network Error") };
    const screen = await renderLive(intl(<NewCloudKeyDialog onCreated={() => undefined} />));
    await screen.byAttribute("data-trigger", "")[0]?.click();
    expect(screen.text()).toContain("The agents could not be loaded: Network Error");
    expect(screen.byTag("select")[0]?.disabled).toBe(true);
  });

  /** The register dialog sends no cloud key without an agent and says which field is missing. */
  test("the register dialog asks for the agent before it sends anything", async () => {
    viewAs("ADMIN");
    let calls = 0;
    createMachine = () => {
      calls += 1;
      return new Promise(() => undefined);
    };
    const screen = await renderLive(intl(<NewCloudKeyDialog onCreated={() => undefined} />));
    await screen.byAttribute("data-trigger", "")[0]?.click();
    await screen.byTag("input")[0]?.change("cloud");
    await screen.byTag("form")[0]?.submit();
    expect(calls).toBe(0);
    expect(screen.byAttribute("role", "alert")[0]?.text).toBe("Choose the agent.");
  });

  test("the register dialog shows a refusal and reveals no key", async () => {
    viewAs("ADMIN");
    listed = [machine()];
    createMachine = async () => {
      throw new SkillsApiError("conflict", 409, "SKL_VAL_006");
    };
    const screen = await renderLive(page());
    await triggers(screen, "New cloud key")[0]?.click();
    await screen.byTag("select")[0]?.change(AGENT.id);
    await screen.byTag("input")[0]?.change("cloud");
    await screen.byTag("form")[0]?.submit();
    await screen.settle();
    expect(screen.byAttribute("role", "alert")[0]?.text).toBe(
      "This user already has an active machine with that name."
    );
    expect(screen.byText("Cloud key for Pentest agent")).toBeNull();
  });
});

/** A request that answers when the test says so. */
function pending<T>(): { promise: Promise<T>; answer: (value: T) => void } {
  let resolve: (value: T) => void = () => undefined;
  const promise = new Promise<T>((settle) => {
    resolve = settle;
  });
  return { promise, answer: (value: T) => resolve(value) };
}

/** One way to register from the empty state, and what its reveal shows. */
type RegisterPath = {
  name: string;
  viewer: OrganizationRole;
  trigger: string;
  fill: (screen: Screen) => Promise<void>;
  machine: MachineResponse;
  title: string;
  stored: string;
  /** Whether the reveal gives the command that stores the token in the viewer's own environment. */
  personal: boolean;
};

const REGISTER_PATHS: RegisterPath[] = [
  {
    name: "an agent's cloud key",
    viewer: "ADMIN",
    trigger: "New cloud key",
    fill: async (screen: Screen) => {
      await screen.byTag("select")[0]?.change(AGENT.id);
      await screen.byTag("input")[0]?.change("cloud");
    },
    machine: CLOUD_KEY,
    title: "Cloud key for Pentest agent",
    stored: "I stored the key",
    personal: false,
  },
  {
    name: "a person's machine token",
    viewer: "MEMBER",
    trigger: "New machine",
    fill: async (screen: Screen) => {
      await screen.byTag("input")[0]?.change("work-laptop");
    },
    machine: machine({
      id: "m-3",
      userId: "user-admin",
      userDisplayName: "Sam Member",
      machineName: "work-laptop",
    }),
    title: "Machine token for work-laptop",
    stored: "I stored the token",
    personal: true,
  },
];

/** Whether registering answers before or after the reloaded list is drawn; either happens. */
const ANSWER_ORDERS = ["before", "after"] as const;

/**
 * Registers from the empty state's button and reloads the list with the new
 * machine, which swaps the empty state, and the dialog in it, for the table.
 */
async function registerFromEmptyState(
  path: RegisterPath,
  answer: (typeof ANSWER_ORDERS)[number]
): Promise<Screen> {
  viewAs(path.viewer);
  const request = pending<ApiResponse<MachineCreatedResponse>>();
  createMachine = () => request.promise;
  const screen = await renderLive(page());
  expect(screen.text()).toContain("No machine sends data yet");
  const buttons = triggers(screen, path.trigger);
  // The toolbar's button, then the empty state's.
  expect(buttons).toHaveLength(2);
  await buttons[1]?.click();
  await path.fill(screen);
  await screen.byTag("form")[0]?.submit();

  const reload = async () => {
    listed = [path.machine];
    await screen.rerender(page());
  };
  if (answer === "after") await reload();
  await screen.act(() => request.answer(created(path.machine)));
  if (answer === "before") await reload();
  await screen.settle();
  expect(screen.text()).not.toContain("No machine sends data yet");
  return screen;
}

describe("a token registered from the empty state", () => {
  for (const path of REGISTER_PATHS) {
    test.each(ANSWER_ORDERS)(
      `shows ${path.name} once when registering answers %s the reloaded list is drawn`,
      async (answer) => {
        const screen = await registerFromEmptyState(path, answer);
        expect(screen.byText(path.title)).not.toBeNull();
        expect(screen.text().split("kyt_plaintext")).toHaveLength(2);
        expect(screen.text().includes("kagi secrets set")).toBe(path.personal);
        // The dialog let go of its copy once the page held the token.
        expect(creationResets).toBe(1);
      }
    );

    test(`clears ${path.name} from the page once its reveal closes`, async () => {
      const screen = await registerFromEmptyState(path, "after");
      await screen.byText(path.stored)?.click();
      expect(screen.byText(path.title)).toBeNull();
      expect(screen.text()).not.toContain("kyt_plaintext");
    });
  }
});
