import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { createContext, useContext, useEffect, useRef, useState, type ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import { battlefieldParams } from "../hooks/use-battlefield-params";
import { RELATION_KEYS } from "../hooks/query-keys";
import { battlefieldStageSelectId, type BattlefieldResponse } from "../lib/battlefield";
import type { BattlefieldSignal } from "../lib/battlefield-overview";
import type { PipelineStage, RelationListItem, RelationOwnerCandidate } from "../schemas";

// The battlefield with its real query, stage move hook, tiles, drawer and
// cards. The server, the organization, the toasts and the URL state are
// stand-ins; the sheet is a Radix portal that needs a browser, so its content
// renders in place while it is open, closes on Escape and runs its focus
// handlers when it mounts and unmounts, as Radix does.
let server: RelationListItem[];
let moveAnswer: (relationId: string, stage: PipelineStage) => Promise<unknown>;
type Params = {
  stage: PipelineStage | null;
  signal: BattlefieldSignal | null;
  owner: string | null;
};
let initialParams: Params;
let candidates: RelationOwnerCandidate[];
let draftsAnswer: () => Promise<unknown>;
const moves: { relationId: string; stage: PipelineStage }[] = [];
const paramUpdates: unknown[] = [];
const toasts: { kind: string; message: string }[] = [];

const actualApi = { ...(await import("../api")) };
const actualOutreachApi = { ...(await import("@/features/outreaches/api")) };
const actualOrganization = { ...(await import("@/hooks/use-organization-id")) };
const actualSonner = { ...(await import("sonner")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualParams = { ...(await import("../hooks/use-battlefield-params")) };
const actualSheet = { ...(await import("@oba/ui/sky/sheet")) };

mock.module("../api", () => ({
  ...actualApi,
  getRelationBattlefield: () =>
    Promise.resolve({ success: true, message: "", data: server.map((item) => ({ ...item })) }),
  changeRelationStage: (relationId: string, stage: PipelineStage) => {
    moves.push({ relationId, stage });
    return moveAnswer(relationId, stage);
  },
  listRelationOwnerCandidates: () =>
    Promise.resolve({ success: true, message: "", data: candidates }),
}));
mock.module("@/features/outreaches/api", () => ({
  ...actualOutreachApi,
  listOutreaches: () => draftsAnswer(),
}));
mock.module("@/hooks/use-organization-id", () => ({
  ...actualOrganization,
  useOrganizationId: () => "org-1",
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    success: (message: string) => toasts.push({ kind: "success", message }),
    info: (message: string) => toasts.push({ kind: "info", message }),
    error: (message: string) => toasts.push({ kind: "error", message }),
  },
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({
    href,
    children,
    id,
  }: {
    href: string | { pathname: string; query: Record<string, string> };
    children: ReactNode;
    id?: string;
  }) => (
    <a
      id={id}
      href={typeof href === "string" ? href : `${href.pathname}?${new URLSearchParams(href.query)}`}
    >
      {children}
    </a>
  ),
}));
mock.module("../hooks/use-battlefield-params", () => ({
  ...actualParams,
  useBattlefieldParams: () => {
    const [params, setParams] = useState<Params>(initialParams);
    return [
      params,
      // As nuqs does, an update changes only the keys it names.
      (update: Partial<Params>) => {
        paramUpdates.push(update);
        setParams((current) => ({ ...current, ...update }));
        return Promise.resolve();
      },
    ];
  },
}));
type AutoFocusHandler = (event: { preventDefault: () => void }) => void;
function autoFocusEvent() {
  const event = {
    defaultPrevented: false,
    preventDefault: () => {
      event.defaultPrevented = true;
    },
  };
  return event;
}
const SheetClose = createContext<(open: boolean) => void>(() => undefined);
function MockSheetContent({
  children,
  onOpenAutoFocus,
  onCloseAutoFocus,
}: {
  children: ReactNode;
  onOpenAutoFocus?: AutoFocusHandler;
  onCloseAutoFocus?: AutoFocusHandler;
}) {
  const onOpenChange = useContext(SheetClose);
  const content = useRef<HTMLDivElement>(null);
  useEffect(() => {
    // Radix moves the focus into the sheet on open and, on close, to its
    // trigger or else the page body, unless the handler prevents it.
    const opened = autoFocusEvent();
    onOpenAutoFocus?.(opened);
    if (!opened.defaultPrevented) content.current?.focus();
    return () => {
      const closed = autoFocusEvent();
      onCloseAutoFocus?.(closed);
      if (!closed.defaultPrevented) document.body.focus();
    };
    // The handlers run once per open, as the focus scope's mount and unmount.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  return (
    <div
      ref={content}
      role="dialog"
      onKeyDown={(event) => event.key === "Escape" && onOpenChange(false)}
    >
      {children}
    </div>
  );
}
mock.module("@oba/ui/sky/sheet", () => ({
  ...actualSheet,
  Sheet: ({
    open,
    onOpenChange,
    children,
  }: {
    open: boolean;
    onOpenChange: (open: boolean) => void;
    children: ReactNode;
  }) =>
    open ? (
      <SheetClose.Provider value={onOpenChange}>
        <div>{children}</div>
      </SheetClose.Provider>
    ) : null,
  SheetContent: MockSheetContent,
  SheetHeader: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  SheetTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  SheetDescription: ({ children }: { children: ReactNode }) => <p>{children}</p>,
}));

afterAll(() => {
  mock.module("../api", () => actualApi);
  mock.module("@/features/outreaches/api", () => actualOutreachApi);
  mock.module("@/hooks/use-organization-id", () => actualOrganization);
  mock.module("sonner", () => actualSonner);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("../hooks/use-battlefield-params", () => actualParams);
  mock.module("@oba/ui/sky/sheet", () => actualSheet);
});

const { RelationBattlefieldView } = await import("./relation-battlefield-view");

const tr = en.relations.battlefield;

function relation(
  id: string,
  name: string,
  stage: PipelineStage,
  expectedValue: number | null,
  type: "LEAD" | "CUSTOMER" = "LEAD",
  overrides: Partial<RelationListItem> = {}
): RelationListItem {
  return {
    id,
    name,
    website: null,
    type,
    stage,
    owner: { id: "u-1", name: "Ann Owner" },
    mainPersonContactName: null,
    mainPersonContactEmail: null,
    mainBusinessContactEmail: null,
    expectedValue,
    campaignId: null,
    updatedAt: new Date(Date.now() - 24 * 60 * 60 * 1000).toISOString(),
    ...overrides,
  };
}

function candidate(userId: string, firstName: string): RelationOwnerCandidate {
  return {
    userId,
    email: `${userId}@example.com`,
    firstName,
    lastName: null,
    role: "MEMBER",
    otakAccess: true,
  };
}

beforeEach(() => {
  server = [
    relation("r-1", "Acme BV", "WARM", 1000),
    relation("r-2", "Beta BV", "WARM", 500),
    relation("r-3", "Gamma BV", "NEW", null),
    relation("r-4", "Delta BV", "CLOSED", 2000, "CUSTOMER"),
    relation("r-5", "Epsilon BV", "LOST", null),
  ];
  moveAnswer = (relationId, stage) => {
    server = server.map((item) =>
      item.id === relationId
        ? { ...item, stage, type: stage === "CLOSED" ? "CUSTOMER" : item.type }
        : item
    );
    return Promise.resolve({ success: true, message: "", data: null });
  };
  initialParams = { stage: null, signal: null, owner: null };
  candidates = [candidate("u-1", "Ann"), candidate("u-2", "Bob")];
  draftsAnswer = () => Promise.resolve({ success: true, message: "", data: [] });
  moves.length = 0;
  paramUpdates.length = 0;
  toasts.length = 0;
});

afterEach(async () => {
  await cleanup();
});

async function render(): Promise<Screen> {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, staleTime: Infinity } },
  });
  const battlefield: BattlefieldResponse = { success: true, message: "", data: [...server] };
  queryClient.setQueryData(RELATION_KEYS.battlefield("org-1"), battlefield);
  const screen = await renderLive(
    <QueryClientProvider client={queryClient}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <RelationBattlefieldView />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
  await screen.settle();
  return screen;
}

function tile(screen: Screen, label: string) {
  const [found] = screen.byAttribute("aria-label", label);
  if (found === undefined) throw new Error(`No tile named "${label}"`);
  return found;
}

type RenderedNode = {
  childNodes: RenderedNode[];
  focus: () => void;
  [key: string]: unknown;
};

/**
 * Puts the focus on a control, as a keyboard user reaching it with Tab would.
 * The screen's handles cannot focus, so the rendered node is found by the
 * props React keeps on it, and the stand-in DOM's nodes count as HTMLElement.
 */
function focusControl(label: string, prop = "aria-label"): void {
  const body = (document as unknown as { body: RenderedNode }).body;
  (globalThis as Record<string, unknown>).HTMLElement = body.constructor;
  const nodes = (node: RenderedNode): RenderedNode[] => [node, ...node.childNodes.flatMap(nodes)];
  const found = nodes(body).find((node: RenderedNode) => {
    const propsKey = Object.keys(node).find((key: string) => key.startsWith("__reactProps$"));
    return propsKey !== undefined && (node[propsKey] as Record<string, unknown>)[prop] === label;
  });
  if (found === undefined) throw new Error(`No control with ${prop} "${label}"`);
  found.focus();
}

describe("RelationBattlefieldView", () => {
  test("shows every stage as a tile, the open pipeline and the win rate", async () => {
    const screen = await render();

    expect(screen.text()).toContain("Open pipeline: 3 leads, €1,500");
    tile(screen, "Warm, 2 leads, €1,500");
    tile(screen, "New, 1 lead, No value");
    tile(screen, "Proposal, 0 leads, No value");
    tile(screen, "Closed (won), 1 relation, €2,000, 50% won, all time");
    tile(screen, "Direct, 0 relations, No value");
    expect(screen.text()).toContain("50% won, all time");
    expect(screen.byAttribute("role", "dialog")).toHaveLength(0);
  });

  test("a tile click opens the stage's drawer and puts the stage in the URL", async () => {
    const screen = await render();

    await tile(screen, "Warm, 2 leads, €1,500").click();

    expect(paramUpdates).toEqual([{ stage: "WARM", signal: null }]);
    const [drawer] = screen.byAttribute("role", "dialog");
    expect(drawer?.text).toContain("Acme BV");
    expect(drawer?.text).toContain("Beta BV");
    expect(drawer?.text).not.toContain("Gamma BV");
    expect(drawer?.text).toContain("2 relations · €1,500");
    expect(screen.byText(tr.openInList)?.attribute("href")).toBe("/relations?stage=WARM");
  });

  test("Escape closes the drawer and gives the focus back to the tile that opened it", async () => {
    const screen = await render();
    const label = "Warm, 2 leads, €1,500";
    focusControl(label);

    await tile(screen, label).click();
    await screen.byAttribute("role", "dialog")[0]?.keyDown("Escape");

    expect(paramUpdates).toEqual([
      { stage: "WARM", signal: null },
      { stage: null, signal: null },
    ]);
    expect(screen.byAttribute("role", "dialog")).toHaveLength(0);
    expect(tile(screen, label).focused()).toBe(true);
  });

  test("a stage in the URL opens its drawer on load", async () => {
    initialParams.stage = "LOST";
    const screen = await render();

    expect(screen.byAttribute("role", "dialog")[0]?.text).toContain("Epsilon BV");
  });

  test("a stage value that is no stage opens nothing", () => {
    expect(battlefieldParams.stage.parse("BOGUS")).toBeNull();
    expect(battlefieldParams.stage.parse("warm")).toBeNull();
    expect(battlefieldParams.stage.parse("WARM")).toBe("WARM");
  });

  test("a lead moved in the drawer stays there with its new stage, and the tiles follow", async () => {
    initialParams.stage = "WARM";
    const screen = await render();

    await screen.byAttribute("id", battlefieldStageSelectId("r-1"))[0]?.change("PROPOSAL");
    await screen.settle();

    expect(moves).toEqual([{ relationId: "r-1", stage: "PROPOSAL" }]);
    const [drawer] = screen.byAttribute("role", "dialog");
    expect(drawer?.text).toContain("Acme BV");
    expect(screen.byAttribute("id", battlefieldStageSelectId("r-1"))[0]?.value).toBe("PROPOSAL");
    tile(screen, "Warm, 1 lead, €500");
    tile(screen, "Proposal, 1 lead, €1,000");
    expect(screen.text()).toContain("Acme BV moved to Proposal.");
  });

  test("a move the server refuses goes back, with a message", async () => {
    initialParams.stage = "WARM";
    moveAnswer = () =>
      Promise.reject(new ApiError("conflict", { status: 409, code: "REL_STAGE_001" }));
    const screen = await render();

    await screen.byAttribute("id", battlefieldStageSelectId("r-1"))[0]?.change("PROPOSAL");
    await screen.settle();

    expect(screen.byAttribute("id", battlefieldStageSelectId("r-1"))[0]?.value).toBe("WARM");
    tile(screen, "Warm, 2 leads, €1,500");
    tile(screen, "Proposal, 0 leads, No value");
    expect(toasts.filter((toast) => toast.kind === "error")).toHaveLength(1);
  });

  test("a lead moved to Closed (won) becomes a customer and says so", async () => {
    initialParams.stage = "WARM";
    const screen = await render();

    await screen.byAttribute("id", battlefieldStageSelectId("r-2"))[0]?.change("CLOSED");
    await screen.settle();

    expect(screen.byAttribute("id", battlefieldStageSelectId("r-2"))).toHaveLength(0);
    expect(screen.byText("Beta BV")?.attribute("href")).toBe("/relations/r-2");
    expect(toasts).toEqual([
      {
        kind: "success",
        message: "Beta BV is now a customer (stage Closed (won)). It is no longer a lead.",
      },
    ]);
  });

  /** "All" is the way from a short list to every lead it points at, and only one drawer is ever open. */
  test("a list's All opens the signal's drawer, puts the signal in the URL and clears the stage", async () => {
    initialParams.stage = "NEW";
    const screen = await render();

    await screen.byText("All 2")?.click();

    expect(paramUpdates).toEqual([{ signal: "hot", stage: null }]);
    const [drawer] = screen.byAttribute("role", "dialog");
    expect(drawer?.text).toContain(tr.act.hot);
    expect(drawer?.text).toContain("2 relations · €1,500");
    expect(drawer?.text.indexOf("Acme BV")).toBeLessThan(drawer?.text.indexOf("Beta BV") ?? -1);
    expect(drawer?.text).not.toContain("Gamma BV");
  });

  /** A list emptied from its drawer keeps its All button, so the focus has somewhere to go back to. */
  test("Escape after the last lead of a list moved away gives the focus back to its All", async () => {
    server = server.filter((item) => item.id !== "r-2");
    const screen = await render();
    focusControl("All 1", "children");

    await screen.byText("All 1")?.click();
    await screen.byAttribute("id", battlefieldStageSelectId("r-1"))[0]?.change("CLOSED");
    await screen.settle();
    await screen.byAttribute("role", "dialog")[0]?.keyDown("Escape");

    expect(screen.byAttribute("role", "dialog")).toHaveLength(0);
    expect(screen.text()).toContain(`${tr.act.hot} (0)`);
    // Every list reads "All 0" now; the hot list is the first of them.
    const [hotAll] = screen.byTag("button").filter((button) => button.text === "All 0");
    expect(hotAll?.focused()).toBe(true);
  });

  /** A hand-edited or stale link must not hide deals behind a filter nobody can see. */
  test("a signal or owner value that is unknown is ignored", async () => {
    expect(battlefieldParams.signal.parse("cold")).toBeNull();
    expect(battlefieldParams.signal.parse("quiet")).toBe("quiet");
    initialParams.owner = "ghost";
    const screen = await render();

    tile(screen, "Warm, 2 leads, €1,500");
    expect(screen.byAttribute("aria-label", "Owner")[0]?.value).toBe("");
  });

  /** One salesperson sees only their own deals, and "No owner" finds the ones nobody works. */
  test("the owner filter narrows the tiles and the lists", async () => {
    server = server.map((item) =>
      item.id === "r-2"
        ? { ...item, owner: { id: "u-2", name: "Bob" } }
        : item.id === "r-3"
          ? { ...item, owner: null }
          : item
    );
    const screen = await render();
    tile(screen, "New, 1 lead, No value, 1 no owner");

    await screen.byAttribute("aria-label", "Owner")[0]?.change("u-2");

    expect(paramUpdates).toEqual([{ owner: "u-2" }]);
    tile(screen, "Warm, 1 lead, €500");
    tile(screen, "New, 0 leads, No value");
    expect(screen.text()).toContain(`${tr.act.hot} (1)`);
    expect(screen.text()).not.toContain("Acme BV");

    await screen.byAttribute("aria-label", "Owner")[0]?.change("none");

    tile(screen, "Warm, 0 leads, No value");
    tile(screen, "New, 1 lead, No value, 1 no owner");
    expect(screen.text()).toContain(`${tr.act.unowned} (1)`);
    expect(screen.byText("Gamma BV")?.attribute("href")).toBe("/relations/r-3");
  });

  /** A lead nobody touched for weeks is counted on its tile and listed with its age. */
  test("a quiet lead shows on its tile and in Gone quiet with its age", async () => {
    server = [
      ...server,
      relation("r-6", "Zeta BV", "CONTACTED", 300, "LEAD", {
        updatedAt: new Date(Date.now() - 20 * 24 * 60 * 60 * 1000).toISOString(),
      }),
    ];
    const screen = await render();

    tile(screen, "Contacted, 1 lead, €300, 1 quiet");
    expect(screen.text()).toContain(`${tr.act.quiet} (1)`);
    expect(screen.text()).toContain("20 days");
  });

  /** Unsent drafts are work waiting; the chip links to them. */
  test("the drafts chip shows the count of unsent drafts and links to them", async () => {
    draftsAnswer = () =>
      Promise.resolve({
        success: true,
        message: "",
        data: [],
        pagination: {
          totalElements: 3,
          totalPages: 3,
          currentPage: 1,
          pageSize: 1,
          first: true,
          last: false,
          empty: false,
        },
      });
    const screen = await render();

    expect(screen.byText("3 outreach drafts not sent")?.attribute("href")).toBe(
      "/outreaches?status=DRAFT"
    );
  });

  /** A failed count must not look like "no drafts". */
  test("the drafts chip says so when the count cannot be loaded", async () => {
    draftsAnswer = () => Promise.reject(new ApiError("down", { status: 500, code: "X" }));
    const screen = await render();

    expect(screen.text()).toContain(tr.draftsError);
    expect(screen.text()).not.toContain("not sent");
  });
});
