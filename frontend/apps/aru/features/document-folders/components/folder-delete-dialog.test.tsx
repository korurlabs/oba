import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { DocumentFolder } from "../schemas";

// The dialog shell needs a browser, so it renders in place while open. The
// texts, the button state and the delete hook are real; the folder list, the
// organization and the toasts are stand-ins, and the delete call records the
// id it is sent and answers as `outcome` says.

let folders: DocumentFolder[];
let deleted: string[];
let outcome: "success" | "refused" | "pending";
let closed: number;
let errorToasts: string[];
// The server's message of a refusal that has no text of its own, which the dialog shows as sent.
const REFUSAL = "The folder holds a document now";

const actualApi = { ...(await import("../api")) };
const actualOrganization = {
  ...(await import("@oba/shared/features/organizations/hooks/use-organization-id")),
};
const actualSonner = { ...(await import("sonner")) };
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;

mock.module("../api", () => ({
  ...actualApi,
  deleteDocumentFolder: (folderId: string) => {
    deleted.push(folderId);
    if (outcome === "refused") return Promise.reject(new Error(REFUSAL));
    if (outcome === "pending") return new Promise<never>(() => undefined);
    return Promise.resolve(undefined);
  },
}));
mock.module("@oba/shared/features/organizations/hooks/use-organization-id", () => ({
  ...actualOrganization,
  useOrganizationId: () => "org-1",
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    success: () => undefined,
    error: (message: string) => errorToasts.push(message),
  },
}));

const actualHooks = { ...(await import("../hooks/use-document-folders")) };
mock.module("../hooks/use-document-folders", () => ({
  ...actualHooks,
  useDocumentFolders: () => ({ data: { data: folders }, isError: false, error: null }),
}));
mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: ({ open, children }: { open: boolean; children?: ReactNode }) =>
    open ? <div>{children}</div> : null,
  DialogContent: passthrough,
  DialogHeader: passthrough,
  DialogFooter: passthrough,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: passthrough,
}));
afterAll(() => {
  mock.module("../hooks/use-document-folders", () => actualHooks);
  mock.module("../api", () => actualApi);
  mock.module(
    "@oba/shared/features/organizations/hooks/use-organization-id",
    () => actualOrganization
  );
  mock.module("sonner", () => actualSonner);
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
});
afterEach(cleanup);

const { FolderDeleteDialog } = await import("./folder-delete-dialog");

const tr = en.documents;

function folder(id: string, name: string, parentId: string | null, documentCount = 0) {
  return {
    id,
    parentId,
    name,
    documentCount,
    updatedBy: { id: "user-1", displayName: "Merthan Tukus" },
    updatedAt: "2026-12-01T09:00:00Z",
  } satisfies DocumentFolder;
}

const SALES = folder("f-sales", "Sales", null);
const OFFERS = folder("f-offers", "Offers", "f-sales");
const ARCHIVE = folder("f-archive", "Archive", null);

beforeEach(() => {
  folders = [SALES, OFFERS, ARCHIVE];
  deleted = [];
  outcome = "success";
  closed = 0;
  errorToasts = [];
});

async function open(target: DocumentFolder): Promise<Screen> {
  const screen = await renderLive(
    <QueryClientProvider client={new QueryClient()}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <FolderDeleteDialog
          open
          onOpenChange={(next) => (closed += next ? 0 : 1)}
          folder={target}
        />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
  await screen.settle();
  return screen;
}

function button(screen: Screen, label: string) {
  return screen.byTag("button").find((item) => item.text === label);
}

describe("FolderDeleteDialog", () => {
  test("an empty folder is deleted after the confirmation, then the dialog closes", async () => {
    const screen = await open(ARCHIVE);

    expect(screen.text()).toContain("Delete Archive");
    expect(screen.text()).toContain(tr.folders.delete.description);
    expect(button(screen, tr.folders.delete.confirm)?.disabled).toBe(false);

    await button(screen, tr.folders.delete.confirm)?.click();

    expect(deleted).toEqual(["f-archive"]);
    expect(closed).toBe(1);
  });

  test("a folder holding a subfolder says so and holds the button back", async () => {
    const screen = await open(SALES);

    expect(screen.text()).toContain(
      "This folder still holds 1 folder and no documents. Move or delete them first."
    );
    expect(button(screen, tr.folders.delete.confirm)?.disabled).toBe(true);
  });

  test("a folder holding documents says so and holds the button back", async () => {
    const screen = await open(folder("f-archive", "Archive", null, 3));

    expect(screen.text()).toContain("This folder still holds no folders and 3 documents.");
    expect(button(screen, tr.folders.delete.confirm)?.disabled).toBe(true);
  });

  test("a refusal from the server leaves the dialog open with the reason shown, and no toast", async () => {
    outcome = "refused";
    const screen = await open(ARCHIVE);

    await button(screen, tr.folders.delete.confirm)?.click();
    await screen.settle();

    expect(deleted).toEqual(["f-archive"]);
    expect(closed).toBe(0);
    expect(screen.text()).toContain(REFUSAL);
    expect(errorToasts).toEqual([]);
  });

  test("while the delete runs the button waits and Cancel cannot close", async () => {
    outcome = "pending";
    const screen = await open(ARCHIVE);

    await button(screen, tr.folders.delete.confirm)?.click();
    await screen.settle();

    expect(button(screen, tr.detail.deleting)?.disabled).toBe(true);

    await button(screen, tr.form.cancel)?.click();

    expect(closed).toBe(0);
  });
});
