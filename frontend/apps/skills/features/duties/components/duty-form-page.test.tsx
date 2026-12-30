import { afterAll, afterEach, beforeEach, expect, mock, setSystemTime, test } from "bun:test";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";

import sharedMessages from "@oba/shared/locales/en";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import { SkillsApiError } from "@/lib/api/errors";
import { hasRole, type OrganizationRole } from "@/lib/identity/schemas";
import appMessages from "@/locales/en.json";
import type { ApiResponse } from "@/types/api";

import type { DutyDetailResponse } from "../schemas";

// The page, the form, their hooks and the query client are real. The calls to the API, the
// identity and the router are stand-ins.
let role: OrganizationRole;
let organizationId: string;
const ok = <T,>(data: T): ApiResponse<T> => ({ success: true, data }) as ApiResponse<T>;
const getDuty = mock<(dutyId: string) => Promise<ApiResponse<DutyDetailResponse>>>();
const createDuty = mock(async () => ok(null));
const updateDuty = mock(async () => ok(null));
const listAgents = mock<(organizationId: string) => Promise<ApiResponse<never[]>>>(async () =>
  ok([])
);
const listAppAccess = mock(async () => ok([]));
const listAllRepositories = mock(async () => ok([]));
const apiCalls = [getDuty, createDuty, updateDuty, listAgents, listAppAccess, listAllRepositories];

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
    organization: { organizationId, name: "Sample Org", role },
    can: (required: OrganizationRole) => hasRole(role, required),
  }),
}));
mock.module("next/navigation", () => ({
  ...actualNavigation,
  useRouter: () => ({ push: () => undefined }),
}));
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

const { DutyFormPage } = await import("./duty-form-page");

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

const failure = () => new SkillsApiError("The server says no", 500, "GEN_INT_001");

async function open(dutyId?: string) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  // A new element each time, so a rerender reads the identity again.
  const page = () => (
    <QueryClientProvider client={client}>
      <NextIntlClientProvider
        locale="en"
        messages={{ ...sharedMessages, ...appMessages }}
        timeZone="UTC"
      >
        <DutyFormPage dutyId={dutyId} />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
  const screen = await renderLive(page());
  await screen.settle();
  return {
    ...screen,
    client,
    titles: () => screen.byTag("h1").map(({ text }) => text),
    name: () => screen.byTag("input")[0],
    switchTo: async (id: string) => {
      organizationId = id;
      await screen.rerender(page());
      await screen.settle();
    },
  };
}

beforeEach(() => {
  setSystemTime(new Date("2026-12-29T12:00:00Z"));
  role = "ADMIN";
  organizationId = "org-1";
  for (const call of apiCalls) call.mockClear();
  getDuty.mockReset();
  getDuty.mockImplementation(async () => ok(duty));
});
afterEach(async () => {
  await cleanup();
  setSystemTime();
});

test.each([undefined, duty.id])(
  "A8: tells a member why there is no form, and asks the API for nothing (duty %p)",
  async (dutyId) => {
    role = "MEMBER";
    const screen = await open(dutyId);
    expect(screen.text()).toContain(appMessages.duties.cannotShow);
    expect(screen.text()).toContain(appMessages.duties.errors.ORG_SEC_003);
    for (const tag of ["form", "input", "textarea", "select", "button"]) {
      expect(screen.byTag(tag)).toEqual([]);
    }
    for (const call of apiCalls) expect(call).not.toHaveBeenCalled();
  }
);

test.each(["ADMIN", "OWNER"] as const)("shows the empty form for a new duty to %s", async (who) => {
  role = who;
  const screen = await open();
  expect(screen.titles()).toEqual([appMessages.pages.titles.newDuty]);
  expect(screen.byText(appMessages.duties.all)?.attribute("href")).toBe("/duties");
  expect(screen.byTag("form")).toHaveLength(1);
  expect(screen.name()?.value).toBe("");
  expect(getDuty).not.toHaveBeenCalled();
});

test("shows that it loads, then the duty in the form, with the way back to it", async () => {
  getDuty.mockImplementation(() => new Promise<never>(() => undefined));
  const loading = await open(duty.id);
  expect(loading.byAttribute("aria-label", "Loading")).toHaveLength(1);
  expect(loading.byTag("form")).toEqual([]);
  await loading.unmount();

  getDuty.mockImplementation(async () => ok(duty));
  const screen = await open(duty.id);
  expect(getDuty).toHaveBeenLastCalledWith("duty/1");
  expect(screen.titles()).toEqual([appMessages.pages.titles.editDuty]);
  expect(screen.byText(appMessages.duties.form.back)?.attribute("href")).toBe("/duties/duty%2F1");
  expect(screen.name()?.value).toBe("Update dependencies");
  expect(screen.byAttribute("role", "status")).toEqual([]);
});

test("offers another try after a failed load, and then shows the form", async () => {
  getDuty.mockImplementation(async () => {
    throw failure();
  });
  const screen = await open(duty.id);
  expect(screen.text()).toContain(appMessages.duties.loadError);
  expect(screen.text()).toContain("The server says no");
  expect(screen.byTag("form")).toEqual([]);

  getDuty.mockImplementation(async () => ok(duty));
  await screen.byText("Try again")?.click();
  await screen.settle();
  expect(getDuty).toHaveBeenCalledTimes(2);
  expect(screen.name()?.value).toBe("Update dependencies");
  expect(screen.text()).not.toContain(appMessages.duties.loadError);
});

test("keeps the form and its typed text when a later reload fails, and says so above", async () => {
  const screen = await open(duty.id);
  await screen.name()?.change("My name");
  getDuty.mockImplementation(async () => {
    throw failure();
  });
  await screen.act(() => screen.client.refetchQueries());
  await screen.settle();

  const warning = appMessages.duties.reloadFailed.replace("{reason}", "The server says no");
  expect(screen.byAttribute("role", "status").map(({ text }) => text)).toContain(warning);
  expect(screen.name()?.value).toBe("My name");
  expect(screen.text()).not.toContain(appMessages.duties.loadError);
  expect(screen.text().indexOf(warning)).toBeGreaterThan(-1);
  expect(screen.text().indexOf(warning)).toBeLessThan(
    screen.text().indexOf(appMessages.duties.form.editNote)
  );
});

test("starts a new duty's form anew in another organization", async () => {
  const screen = await open();
  await screen.name()?.change("My name");
  await screen.switchTo("org-2");
  expect(screen.name()?.value).toBe("");
  expect(listAgents).toHaveBeenLastCalledWith("org-2");
});

/** The duty of the first organization is still cached, so its form shows again at once. */
test("starts the form of an edited duty anew in another organization", async () => {
  const screen = await open(duty.id);
  getDuty.mockImplementation(async () => ok({ ...duty, name: "Other duty" }));
  await screen.switchTo("org-2");
  expect(screen.name()?.value).toBe("Other duty");
  await screen.name()?.change("Typed in the second organization");
  await screen.switchTo("org-1");
  expect(screen.name()?.value).toBe("Update dependencies");
});
