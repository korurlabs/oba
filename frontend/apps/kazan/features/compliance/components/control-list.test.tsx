import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import type { ControlListResponse } from "../schemas";

// Who the reader is and which controls come back are stand-ins; the list, its
// columns, the access rule and the messages are real.
let role: "OWNER" | "ADMIN" | "MEMBER";

const ORGANIZATION_ID = "org-1";
function makeControl(
  id: string,
  name: string,
  category: ControlListResponse["category"]
): ControlListResponse {
  const number = Number(id.slice(1));
  return {
    id,
    key: `KCTL-${String(number).padStart(2, "0")}`,
    number,
    name,
    description: null,
    expected: `${name} holds`,
    weight: 20,
    category,
    outcome: "FAIL",
    status: "DONE",
    updatedAt: new Date("2026-11-25T08:30:00Z"),
  } as unknown as ControlListResponse;
}

const mfaControl = makeControl("c1", "MFA on admin accounts", "IDENTITY");
let controls: ControlListResponse[];
let filters: {
  status: string | null;
  category: string | null;
  search: string | null;
  key: string | null;
  view: "cards" | "list" | "kanban";
};

const actualGetMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualControls = { ...(await import("../hooks/use-controls")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualNuqs = { ...(await import("nuqs")) };
const actualControlRequirements = { ...(await import("../hooks/use-control-requirements")) };

// The Annex A requirements each control meets, by control id; a control
// missing here meets none.
let requirementsOf: Record<string, { id: string; code: string; title: string }[]>;

const idleMutation = {
  isPending: false,
  variables: undefined,
  mutate: () => undefined,
  mutateAsync: () => Promise.resolve(),
};

mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualGetMe,
  useGetMe: () => ({
    data: {
      data: {
        defaultOrganizationId: ORGANIZATION_ID,
        organizations: [{ id: ORGANIZATION_ID, name: "Org", role }],
      },
    },
  }),
}));
mock.module("../hooks/use-controls", () => ({
  ...actualControls,
  useControls: () => ({
    data: { data: controls },
    isPending: false,
    isError: false,
    isFetching: false,
    refetch: () => Promise.resolve(),
  }),
  useSetControlOutcome: () => idleMutation,
  useSetControlStatus: () => idleMutation,
  useCreateControl: () => ({ isPending: false, mutate: () => undefined }),
  useUpdateControl: () => ({ isPending: false, mutate: () => undefined }),
  useControl: () => ({
    data: undefined,
    isFetching: false,
    isError: false,
    error: null,
    refetch: () => Promise.resolve(),
  }),
  useReloadControl: () => async () => undefined,
  useDeleteControl: () => ({ isPending: false, mutate: () => undefined }),
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ children, href }: { children: React.ReactNode; href: string }) => (
    <a href={href}>{children}</a>
  ),
}));
mock.module("nuqs", () => ({
  ...actualNuqs,
  useQueryStates: () => [filters, () => Promise.resolve(new URLSearchParams())],
}));
mock.module("../hooks/use-control-requirements", () => ({
  ...actualControlRequirements,
  useControlRequirements: (controlId: string) => ({
    requirements: requirementsOf[controlId] ?? [],
    isPending: false,
    isError: false,
  }),
}));

afterAll(() => {
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualGetMe);
  mock.module("../hooks/use-controls", () => actualControls);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("nuqs", () => actualNuqs);
  mock.module("../hooks/use-control-requirements", () => actualControlRequirements);
});

const { ControlList, filterControls, trackControlSave } = await import("./control-list");
const { ControlCard } = await import("./control-card");
const { countControlFilters } = await import("../hooks/use-control-filter-params");

function markup(): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <ControlList />
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  role = "MEMBER";
  controls = [mfaControl];
  filters = { status: null, category: null, search: null, key: null, view: "cards" };
  requirementsOf = {};
});

describe("ControlList write controls", () => {
  test("a MEMBER sees the controls read-only", () => {
    const html = markup();
    expect(html).toContain("MFA on admin accounts");
    expect(html).toContain(en.compliance.controls.readOnly);
    expect(html).toContain(en.compliance.outcomes.FAIL);
    expect(html).not.toContain(`>${en.compliance.controls.add}<`);
    expect(html).not.toContain(en.compliance.controls.edit);
    expect(html).not.toContain(en.compliance.controls.delete);
    // The filters sit behind the filter button; the card's outcome and status are chips.
    expect(html.match(/role="combobox"/g)).toBeNull();
  });

  test.each(["ADMIN", "OWNER"] as const)(
    "an %s gets the add control and no read-only note",
    (value) => {
      role = value;
      const html = markup();
      expect(html).toContain(en.compliance.controls.add);
      expect(html).toContain(en.compliance.controls.edit);
      expect(html).toContain(en.compliance.controls.delete);
      expect(html.match(/role="combobox"/g)).toHaveLength(2);
      expect(html).not.toContain(en.compliance.controls.readOnly);
    }
  );
});

describe("ControlList cards", () => {
  test("shows the description and the fix steps in full, keeping their line breaks", () => {
    const steps = "1. Renew the licence.\n2. Enforce the policy.\n3. Register a key.";
    const description = "A long description that a reader needs in full.\n\nImpact: everything.";
    controls = [{ ...mfaControl, description, expected: steps } as ControlListResponse];
    const html = markup();

    expect(html).toContain(steps);
    expect(html).toContain(description);
    expect(html).toContain("whitespace-pre-line");
    // Nothing on the card cuts its text short.
    const card = html.match(/<article[\s\S]*<\/article>/)?.[0] ?? "";
    expect(card).toContain(steps);
    expect(card).not.toContain("line-clamp");
    expect(card).not.toContain("truncate");
    expect(html).toContain(en.compliance.controls.fields.description);
    expect(html).toContain(en.compliance.controls.fields.expected);
  });
});

describe("ControlList category groups", () => {
  test("shows one header per category in the declared order, uncategorized last", () => {
    controls = [
      makeControl("c1", "Backups restore", "DATA"),
      makeControl("c2", "No category control", null),
      makeControl("c3", "MFA on admin accounts", "IDENTITY"),
      makeControl("c4", "Disk encryption", "DATA"),
    ];
    const html = markup();

    const headers = [
      ...html.matchAll(/<h2 id="[^"]*" class="kazan-grid-heading">([^<]*)<\/h2>/g),
    ].map((match) => match[1]);
    expect(headers).toEqual([
      en.compliance.categories.IDENTITY,
      en.compliance.categories.DATA,
      en.compliance.categories.NONE,
    ]);

    // Each control sits under its own header, in the server's order within it.
    const positions = [
      `>${en.compliance.categories.IDENTITY}</h2>`,
      "MFA on admin accounts",
      `>${en.compliance.categories.DATA}</h2>`,
      "Backups restore",
      "Disk encryption",
      `>${en.compliance.categories.NONE}</h2>`,
      "No category control",
    ].map((text) => html.indexOf(text));
    expect(positions.every((position) => position >= 0)).toBe(true);
    expect([...positions].sort((a, b) => a - b)).toEqual(positions);
  });
});

describe("control card saves", () => {
  function SavingCards({
    rows,
    savingControlIds,
  }: {
    rows: ControlListResponse[];
    savingControlIds: Set<string>;
  }) {
    return (
      <>
        {rows.map((control) => (
          <ControlCard
            key={control.id}
            control={control}
            canManage
            isSaving={savingControlIds.has(control.id)}
            onEdit={() => undefined}
            onDelete={() => undefined}
            onOutcomeChange={() => undefined}
            onStatusChange={() => undefined}
          />
        ))}
      </>
    );
  }

  test("disables the selects of every card whose save is running, and only those", () => {
    const rows = [
      makeControl("c1", "First control", "IDENTITY"),
      makeControl("c2", "Second control", "IDENTITY"),
      makeControl("c3", "Third control", "IDENTITY"),
    ];
    const html = renderToStaticMarkup(
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <SavingCards rows={rows} savingControlIds={new Set(["c1", "c3"])} />
      </NextIntlClientProvider>
    );
    const triggers = html.match(/<button[^>]*role="combobox"[^>]*>/g) ?? [];
    const isDisabled = (label: string) => {
      const trigger = triggers.find((tag) => tag.includes(`aria-label="${label}"`));
      expect(trigger).toBeDefined();
      return / disabled=""/.test(trigger ?? "");
    };
    const { outcome, status } = en.compliance.controls.columns;

    expect(isDisabled(`${outcome}: First control`)).toBe(true);
    expect(isDisabled(`${status}: First control`)).toBe(true);
    expect(isDisabled(`${outcome}: Second control`)).toBe(false);
    expect(isDisabled(`${status}: Second control`)).toBe(false);
    expect(isDisabled(`${outcome}: Third control`)).toBe(true);
    expect(isDisabled(`${status}: Third control`)).toBe(true);
  });

  test("keeps a control saving until its own save answers, whatever another row does", async () => {
    let saving: ReadonlySet<string> = new Set();
    const setSaving = (
      update: ReadonlySet<string> | ((current: ReadonlySet<string>) => ReadonlySet<string>)
    ) => {
      saving = typeof update === "function" ? update(saving) : update;
    };
    const first = Promise.withResolvers<void>();
    const second = Promise.withResolvers<void>();
    const settle = () => new Promise((resolve) => setTimeout(resolve, 0));

    trackControlSave(setSaving, "c1", first.promise);
    trackControlSave(setSaving, "c2", second.promise);
    expect([...saving]).toEqual(["c1", "c2"]);

    second.resolve();
    await settle();
    expect([...saving]).toEqual(["c1"]);

    // A failed save is toasted by the mutation; the row is released all the same.
    first.reject(new Error("save failed"));
    await settle();
    expect(saving.size).toBe(0);
  });
});

describe("ControlList toolbar", () => {
  const positionOf = (html: string, text: string) => {
    const position = html.indexOf(text);
    expect(position).toBeGreaterThanOrEqual(0);
    return position;
  };

  test("puts search first, then the view toggle, the filter button and Add control", () => {
    role = "ADMIN";
    const html = markup();
    const positions = [
      `placeholder="${en.compliance.controls.filter.search}"`,
      `aria-label="${en.views.switchToCards}"`,
      `>${en.filters.title}</span>`,
      `${en.compliance.controls.add}</button>`,
    ].map((text) => positionOf(html, text));
    expect([...positions].sort((a, b) => a - b)).toEqual(positions);
  });

  test("the filter button counts the category and status that narrow the list", () => {
    const badge = (html: string) =>
      html.split(`>${en.filters.title}</span>`)[1]?.split("</button>")[0] ?? "";
    expect(badge(markup())).not.toMatch(/>\d<\/div>/);
    filters = { ...filters, category: "IDENTITY" };
    expect(badge(markup())).toMatch(/>1<\/div>/);
    filters = { ...filters, status: "DONE", search: "mfa" };
    expect(badge(markup())).toMatch(/>2<\/div>/);
  });

  test("countControlFilters counts only category and status", () => {
    expect(countControlFilters({ category: null, status: null })).toBe(0);
    expect(countControlFilters({ category: "NONE", status: null })).toBe(1);
    expect(countControlFilters({ category: "DATA", status: "DONE" })).toBe(2);
  });
});

describe("ControlList filters", () => {
  const mixed = () => [
    makeControl("c1", "MFA on admin accounts", "IDENTITY"),
    makeControl("c2", "Backups restore", "DATA"),
    makeControl("c3", "Admin MFA for break-glass", "IDENTITY"),
    makeControl("c4", "No category control", null),
  ];

  test("filterControls keeps one category, the uncategorized ones, or every control", () => {
    const names = (list: ControlListResponse[]) => list.map((control) => control.name);
    expect(names(filterControls(mixed(), { category: "IDENTITY" }))).toEqual([
      "MFA on admin accounts",
      "Admin MFA for break-glass",
    ]);
    expect(names(filterControls(mixed(), { category: "NONE" }))).toEqual(["No category control"]);
    expect(filterControls(mixed(), { category: null, search: null })).toHaveLength(4);
  });

  test("filterControls matches the key, ignoring case", () => {
    const names = (list: ControlListResponse[]) => list.map((control) => control.name);
    expect(names(filterControls(mixed(), { search: "kctl-03" }))).toEqual([
      "Admin MFA for break-glass",
    ]);
    expect(names(filterControls(mixed(), { search: " KCTL-02 " }))).toEqual(["Backups restore"]);
    expect(filterControls(mixed(), { search: "kctl-" })).toHaveLength(4);
    expect(filterControls(mixed(), { category: "DATA", search: "KCTL-01" })).toHaveLength(0);
  });

  test("filterControls matches the name, ignoring case and surrounding spaces", () => {
    const names = (list: ControlListResponse[]) => list.map((control) => control.name);
    expect(names(filterControls(mixed(), { search: "  mfa " }))).toEqual([
      "MFA on admin accounts",
      "Admin MFA for break-glass",
    ]);
    expect(names(filterControls(mixed(), { category: "IDENTITY", search: "break" }))).toEqual([
      "Admin MFA for break-glass",
    ]);
  });

  test("filterControls with a key keeps only that exact key, ignoring case", () => {
    const keyed = [
      { ...makeControl("c1", "One", "IDENTITY"), key: "KCTL-1" } as ControlListResponse,
      { ...makeControl("c10", "Ten", "IDENTITY"), key: "KCTL-10" } as ControlListResponse,
      { ...makeControl("c19", "Nineteen", "DATA"), key: "KCTL-19" } as ControlListResponse,
    ];
    const names = (list: ControlListResponse[]) => list.map((control) => control.name);
    expect(names(filterControls(keyed, { key: "KCTL-1" }))).toEqual(["One"]);
    expect(names(filterControls(keyed, { key: " kctl-1 " }))).toEqual(["One"]);
    expect(filterControls(keyed, { key: "KCTL-2" })).toHaveLength(0);
    expect(filterControls(keyed, { key: "KCTL-1", category: "DATA" })).toHaveLength(0);
    expect(filterControls(keyed, { key: null })).toHaveLength(3);
  });

  test("a key in the URL shows only that control, with a chip that lifts it", () => {
    controls = [
      { ...makeControl("c1", "One", "IDENTITY"), key: "KCTL-1" } as ControlListResponse,
      { ...makeControl("c10", "Ten", "IDENTITY"), key: "KCTL-10" } as ControlListResponse,
    ];
    filters = { status: null, category: null, search: null, key: "KCTL-1", view: "cards" };
    const html = markup();

    expect(html.match(/<article/g)).toHaveLength(1);
    expect(html).toContain(">One<");
    expect(html).not.toContain(">Ten<");
    expect(html).toContain(
      `aria-label="${en.compliance.controls.filter.clearKey.replace("{key}", "KCTL-1")}"`
    );
  });

  test("without a key there is no key chip", () => {
    const html = markup();
    expect(html).not.toContain(en.compliance.controls.filter.clearKey.replace("{key}", ""));
  });

  test("a category in the URL shows only that category's cards", () => {
    controls = mixed();
    filters = { status: null, category: "IDENTITY", search: null, key: null, view: "cards" };
    const html = markup();

    expect(html).toContain("MFA on admin accounts");
    expect(html).toContain("Admin MFA for break-glass");
    expect(html).not.toContain("Backups restore");
    expect(html).not.toContain("No category control");
    expect(html.match(/<article/g)).toHaveLength(2);
  });

  test("filters that match nothing say so and offer to clear them", () => {
    controls = mixed();
    filters = { status: null, category: "DATA", search: "mfa", key: null, view: "cards" };
    const html = markup();

    expect(html).not.toContain("<article");
    expect(html).toContain(en.compliance.controls.emptyFiltered);
    expect(html).toContain(en.compliance.controls.filter.clear);
  });
});

describe("ControlList views", () => {
  const mixed = () => [
    makeControl("c1", "MFA on admin accounts", "IDENTITY"),
    {
      ...makeControl("c2", "Backups restore", "DATA"),
      status: "IN_PROGRESS",
    } as ControlListResponse,
    makeControl("c3", "No category control", null),
  ];
  const pressed = (html: string) =>
    [...html.matchAll(/aria-label="([^"]*)" aria-pressed="true"/g)].map((match) => match[1]);

  test("the toggle offers cards, list and kanban, and cards is the default", () => {
    controls = mixed();
    const html = markup();
    expect(html).toContain(`aria-label="${en.views.switchToCards}"`);
    expect(html).toContain(`aria-label="${en.views.switchToList}"`);
    expect(html).toContain(`aria-label="${en.views.switchToKanban}"`);
    expect(pressed(html)).toEqual([en.views.switchToCards]);
    expect(html.match(/<article/g)).toHaveLength(3);
    // Each card leads with its key, above the name, which links to the control's page.
    expect(html.indexOf(">KCTL-01</span>")).toBeGreaterThan(-1);
    expect(html.indexOf(">KCTL-01</span>")).toBeLessThan(
      html.indexOf(">MFA on admin accounts</a></h3>")
    );
  });

  test("the list shows a row per control under a heading row per category", () => {
    controls = mixed();
    filters = { ...filters, view: "list" };
    const html = markup();

    expect(pressed(html)).toEqual([en.views.switchToList]);
    expect(html).not.toContain("<article");
    expect(html).toContain("<table");
    expect(html).toContain(`>${en.compliance.controls.columns.key}<`);
    expect(html).toContain('href="/compliance/controls/KCTL-01">KCTL-01</a>');
    expect(html).toContain(`>MFA on admin accounts</a>`);
    expect(html).toContain(
      `aria-label="${en.compliance.controls.showText}: MFA on admin accounts"`
    );
    const positions = [
      en.compliance.categories.IDENTITY,
      "KCTL-01",
      "MFA on admin accounts",
      en.compliance.categories.DATA,
      "Backups restore",
      en.compliance.categories.NONE,
      "No category control",
    ].map((text) => html.indexOf(`>${text}<`));
    expect(positions.every((position) => position >= 0)).toBe(true);
    expect([...positions].sort((a, b) => a - b)).toEqual(positions);
  });

  test("the list gives an admin selects and a member chips", () => {
    controls = mixed();
    filters = { ...filters, view: "list" };
    expect(markup().match(/role="combobox"/g)).toBeNull();
    role = "ADMIN";
    expect(markup().match(/role="combobox"/g)).toHaveLength(controls.length * 2);
  });

  test("the board shows a column per status with each control in its own", () => {
    controls = mixed();
    filters = { ...filters, view: "kanban" };
    const html = markup();

    expect(pressed(html)).toEqual([en.views.switchToKanban]);
    const columns = [...html.matchAll(/<section aria-label="([^"]*)"/g)].map((match) => match[1]);
    expect(columns).toEqual([
      en.compliance.statuses.NOT_STARTED,
      en.compliance.statuses.IN_PROGRESS,
      en.compliance.statuses.DONE,
      en.compliance.statuses.NOT_APPLICABLE,
    ]);
    const column = (status: string) =>
      html.split(`<section aria-label="${status}"`)[1]?.split("</section>")[0] ?? "";
    expect(column(en.compliance.statuses.IN_PROGRESS)).toContain("Backups restore");
    expect(column(en.compliance.statuses.IN_PROGRESS)).toContain(">KCTL-02</span>");
    expect(column(en.compliance.statuses.DONE)).toContain("MFA on admin accounts");
    expect(column(en.compliance.statuses.DONE)).toContain("No category control");
    expect(column(en.compliance.statuses.NOT_STARTED)).toContain(
      en.compliance.controls.kanban.emptyColumn
    );
  });

  test("only an admin's board cards can be picked up", () => {
    controls = mixed();
    filters = { ...filters, view: "kanban" };
    expect(markup()).not.toContain('aria-roledescription="sortable"');
    role = "OWNER";
    expect(markup().match(/aria-roledescription="sortable"/g)).toHaveLength(3);
  });

  test("every view takes the full width", () => {
    controls = mixed();
    expect(markup()).not.toContain("max-w-6xl");
    filters = { ...filters, view: "list" };
    expect(markup()).not.toContain("max-w-6xl");
    filters = { ...filters, view: "kanban" };
    expect(markup()).not.toContain("max-w-6xl");
  });
});

describe("ControlList Annex A requirements", () => {
  const twoControls = () => [
    makeControl("c1", "MFA on admin accounts", "IDENTITY"),
    makeControl("c84", "Clause-only control", "IDENTITY"),
  ];
  const mfaRequirements = [
    { id: "r-5.17", code: "A.5.17", title: "Authentication information" },
    { id: "r-8.5", code: "A.8.5", title: "Secure authentication" },
  ];
  const noRequirement = en.compliance.controls.noRequirement;

  test.each(["cards", "list", "kanban"] as const)(
    "the %s view links each requirement a control meets and marks a control without one",
    (view) => {
      controls = twoControls();
      requirementsOf = { c1: mfaRequirements };
      filters = { ...filters, view };
      const html = markup();
      expect(html).toContain('href="/compliance/requirements/A.5.17">A.5.17</a>');
      expect(html).toContain('href="/compliance/requirements/A.8.5">A.8.5</a>');
      expect(html.match(new RegExp(noRequirement, "g"))).toHaveLength(1);
    }
  );

  test("the list view has a requirements column", () => {
    controls = twoControls();
    filters = { ...filters, view: "list" };
    expect(markup()).toContain(`>${en.compliance.controls.columns.requirements}<`);
  });

  test("the messages exist in EN, TR and NL", async () => {
    for (const locale of ["tr", "nl"]) {
      const messages = (await import(`@/locales/${locale}.json`)).default as typeof en;
      expect(messages.compliance.controls.noRequirement.length).toBeGreaterThan(0);
      expect(messages.compliance.controls.requirementsUnavailable.length).toBeGreaterThan(0);
      expect(messages.compliance.controls.columns.requirements.length).toBeGreaterThan(0);
    }
  });
});
