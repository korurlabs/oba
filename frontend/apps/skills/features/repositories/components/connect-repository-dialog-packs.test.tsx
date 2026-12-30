import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement, ReactNode } from "react";

import sharedMessages from "@oba/shared/locales/en";

import { SkillsApiError } from "@/lib/api/errors";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import appMessages from "@/locales/en.json";

// The packs are chosen and the form submitted on a live render. The dialog parts are
// plain wrappers (Radix portals out of the tree), the pack list is fixed, and the
// mutation records the request and answers through the callbacks the dialog passes.
type Options = { onSuccess?: (response: unknown) => void; onError?: (error: unknown) => void };
let sent: unknown[] = [];
let lastOptions: Options = {};

const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualHooks = { ...(await import("../hooks/use-repositories")) };
const actualPackHooks = { ...(await import("../hooks/use-repository-packs")) };
const passThrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: ({ open, children }: { open: boolean; children?: ReactNode }) =>
    open ? <div>{children}</div> : null,
  DialogContent: passThrough,
  DialogHeader: passThrough,
  DialogFooter: passThrough,
  DialogTitle: ({ children }: { children?: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children?: ReactNode }) => <p>{children}</p>,
}));
mock.module("../hooks/use-repositories", () => ({
  ...actualHooks,
  useCreateRepository: () => ({
    isPending: false,
    mutate: (body: unknown, options: Options) => {
      sent.push(body);
      lastOptions = options;
    },
  }),
}));

const pack = (id: string, name: string, required: boolean) => ({
  id,
  name,
  required,
  mountPaths: [],
  createdAt: "2026-01-01T00:00:00Z",
});
const PACKS = [
  pack("p-req", "acme", true),
  pack("p-1", "korur", false),
  pack("p-2", "kagi", false),
];
mock.module("../hooks/use-repository-packs", () => ({
  ...actualPackHooks,
  useOrganizationPacksForPicker: () => ({
    data: { data: PACKS },
    error: null,
    refetch: () => undefined,
  }),
}));
afterAll(() => {
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("../hooks/use-repositories", () => actualHooks);
  mock.module("../hooks/use-repository-packs", () => actualPackHooks);
});

const { ConnectRepositoryDialog } = await import("./connect-repository-dialog");

const messages = { ...sharedMessages, ...appMessages };

/** The node inside the app's real English messages, as its provider gives them. */
function intl(node: ReactElement): ReactElement {
  return (
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

const open = () =>
  renderLive(intl(<ConnectRepositoryDialog open onOpenChange={() => undefined} />));

async function fillRemote(screen: Screen): Promise<void> {
  await screen
    .byAttribute("placeholder", "https://github.com/owner/name")[0]
    ?.change("git@h:o/n.git");
}

async function addRow(screen: Screen, packId: string, folder: string): Promise<void> {
  await screen.byText("Add pack")?.click();
  const selects = screen.byAttribute("aria-label", "Pack");
  const folders = screen.byAttribute("aria-label", "Mount folder");
  await selects[selects.length - 1]?.change(packId);
  await folders[folders.length - 1]?.change(folder);
}

beforeEach(() => {
  sent = [];
  lastOptions = {};
});
afterEach(cleanup);

describe("ConnectRepositoryDialog pack rows", () => {
  test("a connect without chosen packs sends no packs key", async () => {
    const screen = await open();
    await fillRemote(screen);
    await screen.byTag("form")[0]?.submit();
    expect(sent).toEqual([{ remoteUrl: "git@h:o/n.git" }]);
  });

  test("a connect sends the chosen rows in order with their folders", async () => {
    const screen = await open();
    await fillRemote(screen);
    await addRow(screen, "p-2", "projects/kagi");
    await addRow(screen, "p-1", "");
    await screen.byTag("form")[0]?.submit();
    expect(sent).toHaveLength(1);
    const body = sent[0] as { remoteUrl: string; packs: { packId: string; rootPath?: unknown }[] };
    expect(body.remoteUrl).toBe("git@h:o/n.git");
    expect(body.packs.map((item) => item.packId)).toEqual(["p-2", "p-1"]);
    expect(body.packs[0]?.rootPath).toBe("projects/kagi");
  });

  test("a row without a pack is refused before any request", async () => {
    const screen = await open();
    await fillRemote(screen);
    await screen.byText("Add pack")?.click();
    await screen.byTag("form")[0]?.submit();
    expect(sent).toEqual([]);
    expect(screen.byAttribute("role", "alert")).toHaveLength(1);
  });

  test("a refusal that names a folder marks that row and shows its message", async () => {
    const screen = await open();
    await fillRemote(screen);
    await addRow(screen, "p-2", "projects/kagi");
    await addRow(screen, "p-1", "docs");
    await screen.byTag("form")[0]?.submit();
    await screen.act(() =>
      lastOptions.onError?.(
        new SkillsApiError("Unscoped rule", 409, "SKL_CFG_034", { folder: "docs" })
      )
    );
    const folders = screen.byAttribute("aria-label", "Mount folder");
    expect(folders.map((field) => field.attribute("aria-invalid"))).toEqual([null, "true"]);
    expect(screen.byAttribute("role", "alert")).toHaveLength(1);
  });

  test("the nothing-approved refusal shows the new text and marks no row", async () => {
    const screen = await open();
    await fillRemote(screen);
    await addRow(screen, "p-1", "");
    await screen.byTag("form")[0]?.submit();
    await screen.act(() =>
      lastOptions.onError?.(new SkillsApiError("None approved", 409, "SKL_CFG_038"))
    );
    expect(screen.text()).toContain(
      "No pack the repository would receive has an approved version yet, so it would get no release. Choose a pack with an approved version, or approve a version first."
    );
    expect(
      screen.byAttribute("aria-label", "Mount folder")[0]?.attribute("aria-invalid")
    ).toBeNull();
  });

  test("editing the rows clears the refusal", async () => {
    const screen = await open();
    await fillRemote(screen);
    await screen.byText("Add pack")?.click();
    await screen.byTag("form")[0]?.submit();
    expect(screen.byAttribute("role", "alert")).toHaveLength(1);
    await screen.byAttribute("aria-label", "Remove the pack")[0]?.click();
    expect(screen.byAttribute("role", "alert")).toHaveLength(0);
  });
});
