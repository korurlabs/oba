import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import sharedEn from "@oba/shared/locales/en.json";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { CloudflareConnection } from "../schemas";

// The page is live: the form, its schema, the fields and the messages are
// real. The list is a value the test sets and the mutations are recorders that
// keep each call with the options the page passes, so a test can answer a save
// with a success or a refusal. The confirm dialog is a button that confirms at
// once, because the dialog itself is shared code with its own tests.
type MutateOptions = { onSuccess?: () => void; onError?: (error: Error) => void };
type Call = { variables: unknown; options?: MutateOptions };

let connections: CloudflareConnection[];
const created: Call[] = [];
const updated: Call[] = [];
const deleted: Call[] = [];

const recorder = (calls: Call[]) => () => ({
  isPending: false,
  mutate: (variables: unknown, options?: MutateOptions) => void calls.push({ variables, options }),
});

const actualHooks = { ...(await import("../hooks/use-cloudflare-connections")) };
const actualConfirm = { ...(await import("@oba/ui/sky/confirm-dialog")) };

mock.module("../hooks/use-cloudflare-connections", () => ({
  ...actualHooks,
  useCloudflareConnections: () => ({
    data: { data: connections },
    isLoading: false,
    isError: false,
    refetch: () => undefined,
  }),
  useCreateCloudflareConnection: recorder(created),
  useUpdateCloudflareConnection: recorder(updated),
  useDeleteCloudflareConnection: recorder(deleted),
}));
mock.module("@oba/ui/sky/confirm-dialog", () => ({
  ...actualConfirm,
  ConfirmDialog: ({ confirmLabel, onConfirm }: { confirmLabel: ReactNode; onConfirm: () => void }) => (
    <button type="button" data-confirm="true" onClick={() => void onConfirm()}>
      {confirmLabel}
    </button>
  ),
}));

afterAll(() => {
  mock.module("../hooks/use-cloudflare-connections", () => actualHooks);
  mock.module("@oba/ui/sky/confirm-dialog", () => actualConfirm);
});

const { CloudflareConnectionTab } = await import("./cloudflare-connection-tab");

const texts = en.integrations.cloudflare;
const AUD = "4714c1358e65fe4b408ad6d432a5f878f08194bdb4752441fd56faefa9b2b6f2";
const OTHER_AUD = "a".repeat(64);

const stored: CloudflareConnection = {
  id: "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b",
  teamDomain: "korur.cloudflareaccess.com",
  audTag: AUD,
  version: 3,
  createdAt: "2026-12-20T03:00:00Z",
  updatedAt: "2026-12-24T09:30:00Z",
};

function page(organizationId = "org-1") {
  return (
    <NextIntlClientProvider locale="en" messages={{ ...sharedEn, ...en }} timeZone="UTC">
      <CloudflareConnectionTab organizationId={organizationId} />
    </NextIntlClientProvider>
  );
}

async function fillAndSubmit(screen: Screen, teamDomain: string, audTag: string): Promise<void> {
  const [domainInput, audInput] = screen.byTag("input");
  await domainInput!.change(teamDomain);
  await audInput!.change(audTag);
  await screen.byTag("form")[0]!.submit();
  await screen.settle();
}

/** Opens the edit form and saves new values, so the test can answer the save. */
async function saveEdit(): Promise<{ screen: Screen; call: Call }> {
  const screen = await renderLive(page());
  await screen.byText(texts.edit)!.click();
  expect(screen.byTag("form")).toHaveLength(1);
  await fillAndSubmit(screen, "office.cloudflareaccess.com", OTHER_AUD);
  expect(updated).toHaveLength(1);
  return { screen, call: updated[0]! };
}

function isEditing(screen: Screen): boolean {
  return screen.byTag("form").length === 1;
}

beforeEach(() => {
  connections = [];
  created.length = 0;
  updated.length = 0;
  deleted.length = 0;
});

afterEach(cleanup);

describe("CloudflareConnectionTab: connect", () => {
  test("passes the typed values, trimmed and in lower case, to the create hook", async () => {
    const screen = await renderLive(page());

    await fillAndSubmit(screen, " Korur.CloudflareAccess.com ", AUD.toUpperCase());

    expect(created.map((call) => call.variables)).toEqual([
      { teamDomain: "korur.cloudflareaccess.com", audTag: AUD },
    ]);
  });

  test("sends nothing for an AUD tag in the wrong format", async () => {
    const screen = await renderLive(page());

    await fillAndSubmit(screen, "korur.cloudflareaccess.com", "not-a-tag");

    expect(created).toEqual([]);
  });

  test("the form gives way to the connection once the list holds it", async () => {
    const screen = await renderLive(page());
    await fillAndSubmit(screen, "korur.cloudflareaccess.com", AUD);

    connections = [stored];
    await screen.rerender(page());

    expect(screen.byTag("form")).toHaveLength(0);
    expect(screen.text()).toContain(stored.teamDomain);
  });

  test("an organization switch empties the typed values", async () => {
    const screen = await renderLive(page("org-1"));
    const [domainInput, audInput] = screen.byTag("input");
    await domainInput!.change("korur.cloudflareaccess.com");
    await audInput!.change(AUD);

    await screen.rerender(page("org-2"));

    expect(screen.byTag("input").map((input) => input.value)).toEqual(["", ""]);
  });
});

describe("CloudflareConnectionTab: edit", () => {
  beforeEach(() => {
    connections = [stored];
  });

  test("sends this connection's id and the version the edit started from", async () => {
    const { call } = await saveEdit();

    expect(call.variables).toEqual({
      connectionId: stored.id,
      data: { teamDomain: "office.cloudflareaccess.com", audTag: OTHER_AUD, version: 3 },
    });
  });

  test("a reload during the edit does not move the version it sends", async () => {
    connections = [{ ...stored, version: 1 }];
    const screen = await renderLive(page());
    await screen.byText(texts.edit)!.click();

    connections = [{ ...stored, version: 2 }];
    await screen.rerender(page());
    await fillAndSubmit(screen, "office.cloudflareaccess.com", OTHER_AUD);

    expect(updated.map((call) => call.variables)).toEqual([
      {
        connectionId: stored.id,
        data: { teamDomain: "office.cloudflareaccess.com", audTag: OTHER_AUD, version: 1 },
      },
    ]);
  });

  test("an organization switch closes the edit, even when the other connection has the same version", async () => {
    const screen = await renderLive(page("org-1"));
    await screen.byText(texts.edit)!.click();

    connections = [{ ...stored, id: "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d" }];
    await screen.rerender(page("org-2"));

    expect(isEditing(screen)).toBe(false);
  });

  test("a success closes the form", async () => {
    const { screen, call } = await saveEdit();

    await screen.act(() => call.options!.onSuccess!());

    expect(isEditing(screen)).toBe(false);
  });

  for (const code of ["CFL_STA_003", "CFL_NOT_001"]) {
    test(`a stale refusal (${code}) closes the form, so the next edit starts from the reloaded version`, async () => {
      const { screen, call } = await saveEdit();

      await screen.act(() => call.options!.onError!(new ApiError("stale", { status: 409, code })));

      expect(isEditing(screen)).toBe(false);
    });
  }

  test("another refusal (CFL_STA_002) keeps the form open with the typed values", async () => {
    const { screen, call } = await saveEdit();

    await screen.act(() =>
      call.options!.onError!(new ApiError("taken", { status: 409, code: "CFL_STA_002" }))
    );

    expect(isEditing(screen)).toBe(true);
    expect(screen.byTag("input")[0]!.value).toBe("office.cloudflareaccess.com");
  });

  test("cancel closes the form without a save", async () => {
    const screen = await renderLive(page());
    await screen.byText(texts.edit)!.click();

    await screen.byText(texts.cancel)!.click();

    expect(isEditing(screen)).toBe(false);
    expect(updated).toEqual([]);
  });
});

describe("CloudflareConnectionTab: delete", () => {
  test("the confirmation deletes this connection's id", async () => {
    connections = [stored];
    const screen = await renderLive(page());

    await screen.byAttribute("data-confirm", "true")[0]!.click();

    expect(deleted.map((call) => call.variables)).toEqual([stored.id]);
  });
});
