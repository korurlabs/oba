import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { DocumentFolder } from "../schemas";

// The dialog shell needs a browser, so it renders in place while open. The
// texts and the button state are real; the folder list is a stand-in and the
// delete mutation records the id it is sent and answers as `outcome` says.

let folders: DocumentFolder[];
let deleted: string[];
let outcome: "success" | "refused";
let pending: boolean;
let closed: number;
// The server's message of a refusal that has no text of its own, which the dialog shows as sent.
const REFUSAL = "The folder holds a document now";

const actualHooks = { ...(await import("../hooks/use-document-folders")) };
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;

mock.module("../hooks/use-document-folders", () => ({
  ...actualHooks,
  useDocumentFolders: () => ({ data: { data: folders }, isError: false, error: null }),
  useDeleteDocumentFolder: () => ({
    isPending: pending,
    mutateAsync: async (folderId: string) => {
      deleted.push(folderId);
      if (outcome === "refused") throw new Error(REFUSAL);
    },
  }),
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
  pending = false;
  closed = 0;
});

async function open(target: DocumentFolder): Promise<Screen> {
  const screen = await renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <FolderDeleteDialog open onOpenChange={(next) => (closed += next ? 0 : 1)} folder={target} />
    </NextIntlClientProvider>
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

  test("a refusal from the server leaves the dialog open with the reason shown", async () => {
    outcome = "refused";
    const screen = await open(ARCHIVE);

    await button(screen, tr.folders.delete.confirm)?.click();
    await screen.settle();

    expect(deleted).toEqual(["f-archive"]);
    expect(closed).toBe(0);
    expect(screen.text()).toContain(REFUSAL);
  });

  test("while the delete runs the button waits and Cancel cannot close", async () => {
    pending = true;
    const screen = await open(ARCHIVE);

    expect(button(screen, tr.detail.deleting)?.disabled).toBe(true);

    await button(screen, tr.form.cancel)?.click();

    expect(closed).toBe(0);
  });
});
