import {
  afterAll,
  afterEach,
  beforeEach,
  describe,
  expect,
  mock,
  setSystemTime,
  spyOn,
  test,
} from "bun:test";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";

import sharedMessages from "@oba/shared/locales/en";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import type { MachineAgent } from "@/features/machines/schemas";
import type { AppAccessResponse } from "@/features/members/schemas";
import type { RepositoryListResponse } from "@/features/repositories/schemas";
import { SkillsApiError } from "@/lib/api/errors";
import { hasRole, type OrganizationRole } from "@/lib/identity/schemas";
import appMessages from "@/locales/en.json";
import type { ApiResponse } from "@/types/api";

import type { DutyCreateRequest, DutyDetailResponse, DutyUpdateRequest } from "../schemas";

// The form, its hooks and the query client are real. The calls to the API, the identity
// and the router are stand-ins.
const ok = <T,>(data: T): ApiResponse<T> => ({ success: true, data }) as ApiResponse<T>;
const push = mock<(href: string) => void>();
const getDuty = mock<(dutyId: string) => Promise<ApiResponse<DutyDetailResponse>>>();
const createDuty = mock<(data: DutyCreateRequest) => Promise<ApiResponse<DutyDetailResponse>>>();
const updateDuty =
  mock<(dutyId: string, data: DutyUpdateRequest) => Promise<ApiResponse<DutyDetailResponse>>>();
const listAgents = mock<() => Promise<ApiResponse<MachineAgent[]>>>();
const listAppAccess = mock<() => Promise<ApiResponse<AppAccessResponse[]>>>();
const listAllRepositories = mock<() => Promise<ApiResponse<RepositoryListResponse[]>>>();

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualIdentity = { ...(await import("@/lib/identity/identity-context")) };
const actualNavigation = { ...(await import("next/navigation")) };
const actualDuties = { ...(await import("../api")) };
const actualMachines = { ...(await import("@/features/machines/api")) };
const actualMembers = { ...(await import("@/features/members/api")) };
const actualRepositories = { ...(await import("@/features/repositories/api")) };
mock.module("@/lib/identity/identity-context", () => ({
  ...actualIdentity,
  useIdentity: () => ({
    organization: { organizationId: "org-1", name: "Sample Org", role: "ADMIN" },
    can: (required: OrganizationRole) => hasRole("ADMIN", required),
  }),
}));
mock.module("next/navigation", () => ({ ...actualNavigation, useRouter: () => ({ push }) }));
mock.module("../api", () => ({ ...actualDuties, getDuty, createDuty, updateDuty }));
mock.module("@/features/machines/api", () => ({ ...actualMachines, listAgents }));
mock.module("@/features/members/api", () => ({ ...actualMembers, listAppAccess }));
mock.module("@/features/repositories/api", () => ({
  ...actualRepositories,
  listAllRepositories,
}));
afterAll(() => {
  mock.module("@/lib/identity/identity-context", () => actualIdentity);
  mock.module("next/navigation", () => actualNavigation);
  mock.module("../api", () => actualDuties);
  mock.module("@/features/machines/api", () => actualMachines);
  mock.module("@/features/members/api", () => actualMembers);
  mock.module("@/features/repositories/api", () => actualRepositories);
});

const { DutyForm } = await import("./duty-form");
const { DutyFormPage } = await import("./duty-form-page");

const agent = (id: string, name: string, changes: Partial<MachineAgent> = {}): MachineAgent => ({
  id,
  name,
  status: "ACTIVE",
  apps: ["SKILLS"],
  ...changes,
});
const person = (userId: string, fullName: string, apps = ["SKILLS"]): AppAccessResponse => ({
  userId,
  fullName,
  apps,
});
const repository = (
  id: string,
  name: string,
  status: RepositoryListResponse["status"] = "ACTIVE"
): RepositoryListResponse => ({
  id,
  name,
  status,
  remoteUrl: `https://git.example.com/${id}.git`,
  createdAt: "2026-12-01T00:00:00Z",
});

const duty: DutyDetailResponse = {
  id: "duty/1",
  name: "Update dependencies",
  status: "STOPPED",
  agent: { id: "agent-1", name: "Builder Bot" },
  namedUser: { id: "user-1", name: "Sample Person" },
  repository: { id: "repo-1", name: "sample-app" },
  workflowName: "maintain",
  maxRunsPerDay: 1,
  maxTicketStartsPerWeek: 3,
  startTime: "06:30",
  goal: "Sample goal",
  version: 7,
};

const FIELDS = [
  "name",
  "goal",
  "agent",
  "person",
  "repository",
  "workflow",
  "time",
  "runs",
  "starts",
] as const;
type FieldName = (typeof FIELDS)[number];
type Typed = Record<FieldName, string>;

/** A form that the API accepts, as a person types it. */
const VALID: Typed = {
  name: "  Weekly report ",
  goal: " Summarise the week.\n",
  agent: "agent-1",
  person: "user-1",
  repository: "repo-1",
  workflow: "weekly-report",
  time: "06:30",
  runs: "2",
  starts: "4",
};

const form = appMessages.duties.form;
const words = form.validation;
const nameTooLong = words.nameTooLong.replace("{max}", "120");
const goalTooLong = words.goalTooLong.replace("{max}", "4000");
const runsRange = words.wholeNumber.replace("{min}", "1").replace("{max}", "10");
const startsRange = words.wholeNumber.replace("{min}", "0").replace("{max}", "20");

/** An element of the stand-in page, for what a handle cannot say: what stands inside what. */
type Element = {
  tagName?: string;
  textContent: string;
  parentNode: Element | null;
  childNodes: Element[];
};

function elements(tag: string, root = document.body as unknown as Element): Element[] {
  const own = root.tagName === tag.toUpperCase() ? [root] : [];
  return [...own, ...root.childNodes.flatMap((child) => elements(tag, child))];
}

function isInside(element: Element, tag: string): boolean {
  for (let at = element.parentNode; at !== null; at = at.parentNode) {
    if (at.tagName === tag.toUpperCase()) return true;
  }
  return false;
}

function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (error: Error) => void;
  const promise = new Promise<T>((yes, no) => {
    resolve = yes;
    reject = no;
  });
  return { promise, resolve, reject };
}

async function render(content: React.ReactNode) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const screen = await renderLive(
    <QueryClientProvider client={client}>
      <NextIntlClientProvider
        locale="en"
        messages={{ ...sharedMessages, ...appMessages }}
        timeZone="Europe/Istanbul"
      >
        {content}
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
  await screen.settle();

  /** The nine controls, found by their kind and their order on screen. */
  const control = (field: FieldName) => {
    const inputs = screen.byTag("input");
    const selects = screen.byTag("select");
    const found = {
      name: inputs[0],
      goal: screen.byTag("textarea")[0],
      agent: selects[0],
      person: selects[1],
      repository: selects[2],
      workflow: inputs[1],
      time: inputs[2],
      runs: inputs[3],
      starts: inputs[4],
    }[field];
    if (!found) throw new Error(`No field ${field}`);
    return found;
  };
  const fill = async (values: Partial<Typed>) => {
    for (const field of FIELDS) {
      const value = values[field];
      if (value !== undefined) await control(field).change(value);
    }
  };
  const submit = async () => {
    await screen.byTag("form")[0]?.submit();
    await screen.settle();
  };
  const buttons = (label: string) => screen.byTag("button").filter(({ text }) => text === label);
  const press = async (label: string) => {
    const button = buttons(label)[0];
    if (!button) throw new Error(`No button ${label}`);
    await button.click();
    await screen.settle();
  };
  return {
    ...screen,
    client,
    control,
    fill,
    submit,
    buttons,
    press,
    values: () => Object.fromEntries(FIELDS.map((field) => [field, control(field).value])),
    invalid: () => FIELDS.filter((field) => control(field).attribute("aria-invalid") === "true"),
    alerts: () => screen.byAttribute("role", "alert").map(({ text }) => text),
    statuses: () => screen.byAttribute("role", "status").map(({ text }) => text),
    /** The option names of the agent, person or repository select. */
    options: (select: 0 | 1 | 2) =>
      elements("option", elements("select")[select]).map(({ textContent }) => textContent),
    /** The container below the form that takes the refusal of a save. */
    refusalContainer: () => screen.byAttribute("tabIndex", "-1")[0],
  };
}

const openNew = () => render(<DutyForm />);
const openEdit = () => render(<DutyFormPage dutyId={duty.id} />);

let warn: ReturnType<typeof spyOn<Console, "warn">>;

beforeEach(() => {
  // A refused save is logged; the tests read what the person sees instead.
  warn = spyOn(console, "warn").mockImplementation(() => undefined);
  setSystemTime(new Date("2026-12-29T12:00:00Z"));
  for (const call of [push, getDuty, createDuty, updateDuty]) call.mockReset();
  getDuty.mockImplementation(async () => ok(duty));
  createDuty.mockImplementation(async () => ok({ ...duty, id: "new/duty" }));
  updateDuty.mockImplementation(async () => ok(duty));
  listAgents.mockReset();
  listAgents.mockImplementation(async () => ok([agent("agent-1", "Builder Bot")]));
  listAppAccess.mockReset();
  listAppAccess.mockImplementation(async () => ok([person("user-1", "Sample Person")]));
  listAllRepositories.mockReset();
  listAllRepositories.mockImplementation(async () => ok([repository("repo-1", "sample-app")]));
});
afterEach(async () => {
  await cleanup();
  warn.mockRestore();
  setSystemTime();
});

describe("saving", () => {
  test("A1: a new duty is sent once, numbers as numbers and texts as typed, and opens", async () => {
    const screen = await openNew();
    await screen.fill(VALID);
    await screen.submit();
    expect(createDuty.mock.calls).toEqual([
      [
        {
          name: "  Weekly report ",
          goal: " Summarise the week.\n",
          agentUserId: "agent-1",
          namedUserId: "user-1",
          repositoryId: "repo-1",
          workflowName: "weekly-report",
          startTime: "06:30",
          maxRunsPerDay: 2,
          maxTicketStartsPerWeek: 4,
        },
      ],
    ]);
    expect(updateDuty).not.toHaveBeenCalled();
    expect(push.mock.calls).toEqual([["/duties/new%2Fduty"]]);
  });

  test("A1: a change is sent with the version that was opened, and opens that duty", async () => {
    updateDuty.mockImplementation(async () => ok({ ...duty, id: "another" }));
    const screen = await openEdit();
    await screen.control("name").change("Weekly report");
    await screen.submit();
    expect(updateDuty.mock.calls).toEqual([
      [
        "duty/1",
        {
          name: "Weekly report",
          goal: "Sample goal",
          agentUserId: "agent-1",
          namedUserId: "user-1",
          repositoryId: "repo-1",
          workflowName: "maintain",
          startTime: "06:30",
          maxRunsPerDay: 1,
          maxTicketStartsPerWeek: 3,
          version: 7,
        },
      ],
    ]);
    expect(createDuty).not.toHaveBeenCalled();
    expect(push.mock.calls).toEqual([["/duties/duty%2F1"]]);
  });

  test("A1: an answer without a duty opens the list", async () => {
    createDuty.mockImplementation(
      async () => ({ success: true }) as ApiResponse<DutyDetailResponse>
    );
    const screen = await openNew();
    await screen.fill(VALID);
    await screen.submit();
    expect(push.mock.calls).toEqual([["/duties"]]);
  });

  test("A1: two submits in a row, and one after the success, send one request", async () => {
    const answer = deferred<ApiResponse<DutyDetailResponse>>();
    createDuty.mockImplementation(() => answer.promise);
    const screen = await openNew();
    await screen.fill(VALID);
    const [element] = screen.byTag("form");
    // Both before the next render, so no disabled button can stop the second one.
    await screen.act(async () => {
      await element?.submit();
      await element?.submit();
    });
    await screen.settle();
    expect(createDuty).toHaveBeenCalledTimes(1);
    expect(screen.buttons(form.create)[0]?.disabled).toBe(true);
    await screen.act(() => answer.resolve(ok(duty)));
    await screen.settle();
    expect(screen.buttons(form.create)[0]?.disabled).toBe(true);
    await screen.submit();
    expect(createDuty).toHaveBeenCalledTimes(1);
    expect(push).toHaveBeenCalledTimes(1);
  });

  test("A1: an answer that arrives after the form is gone moves nobody", async () => {
    const answer = deferred<ApiResponse<DutyDetailResponse>>();
    createDuty.mockImplementation(() => answer.promise);
    const screen = await openNew();
    await screen.fill(VALID);
    await screen.submit();
    expect(createDuty).toHaveBeenCalledTimes(1);
    await screen.unmount();
    await screen.act(() => answer.resolve(ok(duty)));
    await screen.settle();
    expect(push).not.toHaveBeenCalled();
  });
});

describe("choice lists", () => {
  test("A2: offers only those the server accepts, by name, and marks hidden characters", async () => {
    listAgents.mockImplementation(async () =>
      ok([
        agent("a-2", "Writer Bot"),
        agent("a-3", "Disabled Bot", { status: "DISABLED" }),
        agent("a-4", "Other App Bot", { apps: ["KAZAN"] }),
        agent("a-5", "No App Bot", { apps: undefined }),
        agent("a-1", "Builder\u202EBot"),
      ])
    );
    listAppAccess.mockImplementation(async () =>
      ok([person("u-2", "Zed Sample"), person("u-3", "No Access", []), person("u-1", "Amy Sample")])
    );
    listAllRepositories.mockImplementation(async () =>
      ok([
        repository("r-2", "web-app"),
        repository("r-3", "old-app", "ARCHIVED"),
        repository("r-1", "api-app"),
      ])
    );
    const screen = await openNew();
    expect(screen.options(0)).toEqual([
      form.agentUserId.choose,
      "Builder⟨U+202E⟩Bot",
      "Writer Bot",
    ]);
    expect(screen.options(1)).toEqual([form.namedUserId.choose, "Amy Sample", "Zed Sample"]);
    expect(screen.options(2)).toEqual([form.repositoryId.choose, "api-app", "web-app"]);
  });

  test("A2: keeps what an edited duty holds, although it may no longer be chosen", async () => {
    listAgents.mockImplementation(async () =>
      ok([agent("agent-1", "Builder Bot", { status: "DISABLED" }), agent("a-2", "Writer Bot")])
    );
    listAppAccess.mockImplementation(async () =>
      ok([person("user-1", "Sample Person", []), person("u-2", "Zed Sample")])
    );
    listAllRepositories.mockImplementation(async () =>
      ok([repository("repo-1", "sample-app", "ARCHIVED"), repository("r-2", "web-app")])
    );
    const screen = await openEdit();
    expect(screen.options(0)).toEqual([form.agentUserId.choose, "Builder Bot", "Writer Bot"]);
    expect(screen.options(1)).toEqual([form.namedUserId.choose, "Sample Person", "Zed Sample"]);
    expect(screen.options(2)).toEqual([form.repositoryId.choose, "sample-app", "web-app"]);
    expect([screen.values().agent, screen.values().person, screen.values().repository]).toEqual([
      "agent-1",
      "user-1",
      "repo-1",
    ]);
    // Choosing something else must leave the way back to what the duty holds.
    await screen.fill({ agent: "a-2", person: "u-2", repository: "r-2" });
    expect(screen.options(0)).toEqual([form.agentUserId.choose, "Builder Bot", "Writer Bot"]);
    expect(screen.options(1)).toEqual([form.namedUserId.choose, "Sample Person", "Zed Sample"]);
    expect(screen.options(2)).toEqual([form.repositoryId.choose, "sample-app", "web-app"]);
  });

  test("A2: keeps a chosen entry that a reloaded list no longer holds", async () => {
    const screen = await openNew();
    await screen.fill({ agent: "agent-1" });
    listAgents.mockImplementation(async () => ok([agent("a-2", "Writer Bot")]));
    await screen.act(() => screen.client.refetchQueries());
    await screen.settle();
    expect(screen.options(0)).toContain("Writer Bot");
    expect(screen.options(0)).toContain(form.agentUserId.unnamed);
  });

  test("A2: shows a fallback for a reference without a name", async () => {
    getDuty.mockImplementation(async () =>
      ok({
        ...duty,
        agent: { id: "gone-a", name: null },
        namedUser: { id: "gone-u", name: null },
        repository: { id: "gone-r", name: null },
      })
    );
    const screen = await openEdit();
    expect(screen.options(0)).toContain(form.agentUserId.unnamed);
    expect(screen.options(1)).toContain(form.namedUserId.unnamed);
    expect(screen.options(2)).toContain(form.repositoryId.unnamed);
  });

  const lists = [
    { field: "agent", at: 0, key: "agentUserId", call: listAgents },
    { field: "person", at: 1, key: "namedUserId", call: listAppAccess },
    { field: "repository", at: 2, key: "repositoryId", call: listAllRepositories },
  ] as const;

  test.each(lists)("says that the $field list loads", async ({ at, call }) => {
    call.mockImplementation(() => new Promise<never>(() => undefined));
    const screen = await openNew();
    expect(screen.options(at)).toEqual([appMessages.duties.loading]);
    expect(screen.byTag("select")[at]?.disabled).toBe(false);
  });

  test.each(lists)("says that the $field list is empty", async ({ at, key, call }) => {
    call.mockImplementation(async () => ok([]));
    const screen = await openNew();
    expect(screen.options(at)).toEqual([form[key].choose]);
    expect(screen.text()).toContain(form[key].empty);
    expect(screen.buttons("Try again")).toEqual([]);
  });

  test.each(lists)(
    "says why the $field list failed and asks again, with the focus on the select",
    async ({ field, at, key, call }) => {
      call.mockImplementation(async () => {
        throw new SkillsApiError("The server says no", 500, "GEN_INT_001");
      });
      const screen = await openNew();
      expect(screen.options(at)).toEqual([form.notLoaded]);
      expect(screen.statuses()).toEqual([
        form[key].failed.replace("{reason}", "The server says no"),
      ]);
      expect(call).toHaveBeenCalledTimes(1);
      expect(screen.control(field).focused()).toBe(false);
      await screen.press("Try again");
      expect(call).toHaveBeenCalledTimes(2);
      expect(screen.control(field).focused()).toBe(true);
    }
  );
});

describe("notes and start values", () => {
  test("A3, A4: a new duty starts no ticket work and says that it stays stopped", async () => {
    const screen = await openNew();
    expect(screen.values()).toMatchObject({ runs: "1", starts: "0" });
    expect(screen.text()).toContain(form.ticketStartsHint);
    expect(screen.text()).toContain(form.createNote);
    expect(screen.text()).not.toContain(form.editNote);
  });

  test("A4: an edited duty has its own note", async () => {
    const screen = await openEdit();
    expect(screen.text()).toContain(form.editNote);
    expect(screen.text()).not.toContain(form.createNote);
    expect(screen.values().starts).toBe("3");
  });
});

describe("limits", () => {
  test.each<[string, FieldName, string, string]>([
    ["an empty name", "name", "", words.nameRequired],
    ["a name of 121 characters", "name", "a".repeat(121), nameTooLong],
    ["a hidden character in the name", "name", "Weekly\u200Breport", words.hiddenCharacter],
    ["an empty goal", "goal", "", words.goalRequired],
    ["a goal of 4001 characters", "goal", "a".repeat(4001), goalTooLong],
    ["a hidden character in the goal", "goal", "Sum\u202Eup", words.hiddenCharacter],
    ["an empty workflow", "workflow", "", words.workflowName],
    ["a workflow of 65 characters", "workflow", "a".repeat(65), words.workflowName],
    ["a workflow with a capital", "workflow", "Weekly", words.workflowName],
    ["0 runs", "runs", "0", runsRange],
    ["11 runs", "runs", "11", runsRange],
    ["1.5 runs", "runs", "1.5", runsRange],
    ["-1 ticket starts", "starts", "-1", startsRange],
    ["21 ticket starts", "starts", "21", startsRange],
    ["no number of ticket starts", "starts", "", startsRange],
    ["no time", "time", "", words.startTime],
    ["the time 24:00", "time", "24:00", words.startTime],
    ["no agent", "agent", "", words.agentRequired],
    ["no person", "person", "", words.namedUserRequired],
    ["no repository", "repository", "", words.repositoryRequired],
  ])("refuses %s and sends nothing", async (_case, field, value, message) => {
    const screen = await openNew();
    await screen.fill({ ...VALID, [field]: value });
    await screen.submit();
    expect(screen.alerts()).toEqual([message]);
    expect(screen.invalid()).toEqual([field]);
    expect(createDuty).not.toHaveBeenCalled();
  });

  test.each<[string, FieldName, string, Partial<DutyCreateRequest>]>([
    ["a name of 120 characters", "name", "a".repeat(120), { name: "a".repeat(120) }],
    ["a goal of 4000 characters", "goal", "a".repeat(4000), { goal: "a".repeat(4000) }],
    ["a workflow of 64 characters", "workflow", "a".repeat(64), { workflowName: "a".repeat(64) }],
    ["1 run", "runs", "1", { maxRunsPerDay: 1 }],
    ["10 runs", "runs", "10", { maxRunsPerDay: 10 }],
    ["0 ticket starts", "starts", "0", { maxTicketStartsPerWeek: 0 }],
    ["20 ticket starts", "starts", "20", { maxTicketStartsPerWeek: 20 }],
    ["the time 00:00", "time", "00:00", { startTime: "00:00" }],
    ["the time 23:59", "time", "23:59", { startTime: "23:59" }],
  ])("accepts %s", async (_case, field, value, sent) => {
    const screen = await openNew();
    await screen.fill({ ...VALID, [field]: value });
    await screen.submit();
    expect(createDuty).toHaveBeenCalledTimes(1);
    expect(createDuty.mock.calls[0]?.[0]).toMatchObject(sent);
    expect(screen.invalid()).toEqual([]);
  });

  test.each<[FieldName, number, string]>([
    ["name", 121, words.nameRequired],
    ["goal", 4001, words.goalRequired],
  ])("A6: a blank and too long %s shows its first message only", async (field, length, message) => {
    const screen = await openNew();
    await screen.fill({ ...VALID, [field]: " ".repeat(length) });
    await screen.submit();
    expect(screen.alerts()).toEqual([message]);
  });

  test("A6: every refused field shows one message and is marked, until it is typed in", async () => {
    const screen = await openNew();
    await screen.fill({ runs: "", starts: "" });
    await screen.submit();
    expect(screen.alerts()).toEqual([
      words.nameRequired,
      words.goalRequired,
      words.agentRequired,
      words.namedUserRequired,
      words.repositoryRequired,
      words.workflowName,
      words.startTime,
      runsRange,
      startsRange,
    ]);
    expect(screen.invalid()).toEqual([...FIELDS]);
    await screen.control("name").change("x");
    expect(screen.alerts()).not.toContain(words.nameRequired);
    expect(screen.invalid()).toEqual(FIELDS.filter((field) => field !== "name"));
  });
});

/** What a person types over every field before the save is refused. */
const CHANGED: Typed = {
  name: "My name",
  goal: "My goal",
  agent: "agent-2",
  person: "user-2",
  repository: "repo-2",
  workflow: "my-workflow",
  time: "07:45",
  runs: "3",
  starts: "5",
};

function offerSecondChoices() {
  listAgents.mockImplementation(async () =>
    ok([agent("agent-1", "Builder Bot"), agent("agent-2", "Writer Bot")])
  );
  listAppAccess.mockImplementation(async () =>
    ok([person("user-1", "Sample Person"), person("user-2", "Zed Sample")])
  );
  listAllRepositories.mockImplementation(async () =>
    ok([repository("repo-1", "sample-app"), repository("repo-2", "web-app")])
  );
}

const refuseSave = (code: string) =>
  updateDuty.mockImplementation(async () => {
    throw new SkillsApiError("Conflict", 409, code);
  });

const newer: DutyDetailResponse = {
  ...duty,
  name: "Their name",
  goal: "Their goal",
  status: "ACTIVE",
  version: 8,
};

describe("an older copy", () => {
  test.each(["SKL_DTY_002", "GEN_STA_001"])(
    "A5: %s keeps the typed text, and only the load button takes the newer duty",
    async (code) => {
      offerSecondChoices();
      refuseSave(code);
      const screen = await openEdit();
      await screen.fill(CHANGED);
      getDuty.mockImplementation(async () => ok(newer));
      await screen.submit();

      expect(screen.alerts()).toHaveLength(1);
      expect(screen.alerts()[0]).toContain(form.conflict.title);
      expect(screen.alerts()[0]).toContain(form.conflict.description);
      expect(screen.values()).toEqual(CHANGED);
      expect(screen.text()).toContain("Stopped");
      expect(push).not.toHaveBeenCalled();

      // The query has read the newer duty by now, but the person has not seen it.
      expect(getDuty).toHaveBeenCalledTimes(2);
      await screen.submit();
      expect(updateDuty.mock.calls.map(([, data]) => data.version)).toEqual([7, 7]);
      expect(screen.values()).toEqual(CHANGED);

      const answer = deferred<ApiResponse<DutyDetailResponse>>();
      getDuty.mockClear();
      getDuty.mockImplementation(() => answer.promise);
      const [load] = screen.buttons(form.conflict.load);
      await screen.act(async () => {
        await load?.click();
        await load?.click();
      });
      await screen.settle();
      expect(getDuty).toHaveBeenCalledTimes(1);
      expect(screen.buttons(form.save)[0]?.disabled).toBe(true);
      await screen.submit();
      expect(updateDuty).toHaveBeenCalledTimes(2);

      await screen.act(() => answer.resolve(ok({ ...newer, version: 9 })));
      await screen.settle();
      expect(screen.values()).toEqual({
        name: "Their name",
        goal: "Their goal",
        agent: "agent-1",
        person: "user-1",
        repository: "repo-1",
        workflow: "maintain",
        time: "06:30",
        runs: "1",
        starts: "3",
      });
      expect(screen.text()).toContain("Active");
      expect(screen.text()).not.toContain("Stopped");
      expect(screen.alerts()).toEqual([]);
      expect(screen.buttons(form.save)[0]?.disabled).toBe(false);

      await screen.submit();
      expect(updateDuty.mock.calls.at(-1)?.[1]).toMatchObject({ name: "Their name", version: 9 });
    }
  );

  test("A5: a failed load keeps the fields, says why and can be tried again", async () => {
    offerSecondChoices();
    refuseSave("SKL_DTY_002");
    const screen = await openEdit();
    await screen.fill(CHANGED);
    await screen.submit();
    getDuty.mockImplementation(async () => {
      throw new SkillsApiError("The server says no", 500, "GEN_INT_001");
    });
    await screen.press(form.conflict.load);
    expect(screen.alerts()).toHaveLength(1);
    expect(screen.alerts()[0]).toContain(
      form.conflict.loadFailed.replace("{reason}", "The server says no")
    );
    expect(screen.values()).toEqual(CHANGED);

    getDuty.mockImplementation(async () => ok(newer));
    await screen.press(form.conflict.load);
    expect(screen.values().name).toBe("Their name");
    expect(screen.alerts()).toEqual([]);
    expect(screen.text()).not.toContain("The server says no");
  });
});

describe("other refusals", () => {
  const unreachable = new SkillsApiError("Network Error", null, null, {}, "unreachable");

  test.each<[string, SkillsApiError, string]>([
    [
      "SKL_DTY_003",
      new SkillsApiError("No", 409, "SKL_DTY_003"),
      appMessages.duties.errors.SKL_DTY_003,
    ],
    [
      "SKL_VAL_002",
      new SkillsApiError("No", 400, "SKL_VAL_002"),
      appMessages.duties.errors.SKL_VAL_002,
    ],
    [
      "a network failure",
      unreachable,
      appMessages.apiErrors.unreachable.replace("{reason}", "Network Error"),
    ],
  ])("shows %s, keeps the fields and offers no load", async (_case, error, message) => {
    offerSecondChoices();
    updateDuty.mockImplementation(async () => {
      throw error;
    });
    const screen = await openEdit();
    await screen.fill(CHANGED);
    await screen.submit();
    expect(screen.alerts()).toEqual([message]);
    expect(screen.values()).toEqual(CHANGED);
    expect(screen.buttons(form.conflict.load)).toEqual([]);
    expect(push).not.toHaveBeenCalled();
    // A refused save frees the form for the next one.
    await screen.submit();
    expect(updateDuty).toHaveBeenCalledTimes(2);
  });

  test("A7: no refusal speaks of a start only", () => {
    for (const text of Object.values(appMessages.duties.errors)) {
      expect(text).not.toContain("was not started");
    }
  });
});

describe("keyboard", () => {
  test("A9: every field is a native control in a label, with the buttons outside", async () => {
    for (const call of [listAgents, listAppAccess, listAllRepositories]) {
      call.mockImplementation(async () => {
        throw new SkillsApiError("No", 500, "GEN_INT_001");
      });
    }
    const screen = await openNew();
    const labels = elements("label");
    const controls = (root?: Element) =>
      ["input", "textarea", "select"].flatMap((tag) => elements(tag, root));
    expect(labels).toHaveLength(FIELDS.length);
    expect(labels.map((label) => controls(label).length)).toEqual(FIELDS.map(() => 1));
    expect(controls()).toHaveLength(FIELDS.length);
    expect(elements("button").map((button) => isInside(button, "label"))).toEqual([
      false,
      false,
      false,
      false,
    ]);
    expect(screen.byTag("select").map(({ disabled }) => disabled)).toEqual([false, false, false]);
  });

  test("A5: with no refusal, every button is in the form and only Save submits", async () => {
    for (const call of [listAgents, listAppAccess, listAllRepositories]) {
      call.mockImplementation(async () => {
        throw new SkillsApiError("No", 500, "GEN_INT_001");
      });
    }
    const screen = await openNew();
    expect(elements("button").map((button) => isInside(button, "form"))).toEqual([
      true,
      true,
      true,
      true,
    ]);
    expect(screen.byTag("button").map((button) => [button.text, button.attribute("type")])).toEqual(
      [
        ["Try again", "button"],
        ["Try again", "button"],
        ["Try again", "button"],
        [form.create, "submit"],
      ]
    );
  });

  test("A5: the button that loads the new version stands outside the form", async () => {
    refuseSave("SKL_DTY_002");
    const screen = await openEdit();
    await screen.submit();
    expect(screen.byTag("form")[0]?.text).not.toContain(form.conflict.load);
    expect(screen.byAttribute("role", "alert")[0]?.text).toContain(form.conflict.load);
  });

  test.each<[FieldName, Partial<Typed>]>([
    ["goal", { goal: "", workflow: "" }],
    ["person", { person: "", runs: "0" }],
    ["starts", { starts: "" }],
  ])("A9: a refused form puts the focus on %s, the first refused field", async (first, wrong) => {
    const screen = await openNew();
    await screen.fill({ ...VALID, ...wrong });
    await screen.submit();
    expect(FIELDS.filter((field) => screen.control(field).focused())).toEqual([first]);
  });

  test("A9: a refused save takes the focus to the refusal, and a load to the name", async () => {
    refuseSave("SKL_DTY_002");
    const screen = await openEdit();
    expect(screen.refusalContainer()?.focused()).toBe(false);
    await screen.submit();
    expect(screen.refusalContainer()?.focused()).toBe(true);
    expect(screen.refusalContainer()?.text).toContain(form.conflict.title);
    await screen.press(form.conflict.load);
    expect(screen.control("name").focused()).toBe(true);
  });

  test("A9: any other refused save takes the focus to the refusal too", async () => {
    refuseSave("SKL_DTY_003");
    const screen = await openEdit();
    await screen.submit();
    expect(screen.refusalContainer()?.focused()).toBe(true);
    expect(screen.refusalContainer()?.text).toBe(appMessages.duties.errors.SKL_DTY_003);
  });
});

describe("daily time", () => {
  test("A9: words a typed time in UTC and in the viewer's zone", async () => {
    const screen = await openNew();
    expect(screen.text()).toContain(form.startTimeHint);
    await screen.control("time").change("06:30");
    expect(screen.text()).toContain("06:30 UTC (09:30 GMT+3)");
    expect(screen.text()).not.toContain(form.startTimeHint);
  });

  test.each(["06:", "6:30", "24:00", ""])(
    "keeps the UTC hint for the time %p, without throwing",
    async (time) => {
      const screen = await openNew();
      await screen.control("time").change("06:30");
      await screen.control("time").change(time);
      expect(screen.text()).toContain(form.startTimeHint);
      expect(screen.text()).not.toContain("GMT+3");
    }
  );
});
