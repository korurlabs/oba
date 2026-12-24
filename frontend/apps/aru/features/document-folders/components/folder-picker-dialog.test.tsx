import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { DocumentListItem } from "@oba/shared/features/documents/schemas";
import type { DocumentFolder } from "../schemas";
import type { FolderPickerTarget } from "./folder-picker-dialog";

// The dialog shell needs a browser, so it renders in place while open. The
// tree, the choice and the messages are real; the folder list is a stand-in
// and the move mutations record what they are sent and answer with success.
type Handlers = { onSuccess: () => void };
type FolderQuery = { data?: { data: DocumentFolder[] }; isError: boolean; error: unknown };

let folders: FolderQuery;
let moved: unknown[];
let assigned: unknown[];
let closed: number;

const actualHooks = { ...(await import("../hooks/use-document-folders")) };
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
const recording = (sent: () => unknown[]) => () => ({
  isPending: false,
  mutate: (data: unknown, handlers: Handlers) => {
    sent().push(data);
    handlers.onSuccess();
  },
});

mock.module("../hooks/use-document-folders", () => ({
  ...actualHooks,
  useDocumentFolders: () => ({ ...folders, refetch: () => Promise.resolve() }),
  useMoveDocumentFolder: recording(() => moved),
  useAssignDocumentFolder: recording(() => assigned),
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

const { FolderPickerDialog } = await import("./folder-picker-dialog");

const tr = en.documents;

function folder(id: string, name: string, parentId: string | null): DocumentFolder {
  return {
    id,
    parentId,
    name,
    documentCount: 0,
    updatedBy: { id: "user-1", displayName: "Merthan Tukus" },
    updatedAt: "2026-12-01T09:00:00Z",
  };
}

// Sales > Offers > Signed, and Archive beside Sales.
const SALES = folder("f-sales", "Sales", null);
const OFFERS = folder("f-offers", "Offers", "f-sales");
const SIGNED = folder("f-signed", "Signed", "f-offers");
const ARCHIVE = folder("f-archive", "Archive", null);

const OFFER = { id: "d-1", title: "Offer 2026", folderId: "f-offers" } as DocumentListItem;

beforeEach(() => {
  folders = { data: { data: [SALES, OFFERS, SIGNED, ARCHIVE] }, isError: false, error: null };
  moved = [];
  assigned = [];
  closed = 0;
});

async function open(target: FolderPickerTarget): Promise<Screen> {
  const screen = await renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <FolderPickerDialog open onOpenChange={(next) => (closed += next ? 0 : 1)} target={target} />
    </NextIntlClientProvider>
  );
  await screen.settle();
  return screen;
}

/** The text of every target, in order: the name and the current-place mark. */
function targets(screen: Screen): string[] {
  return screen.byAttribute("role", "radio").map((option) => option.text);
}

function option(screen: Screen, name: string) {
  return screen.byAttribute("role", "radio").find((item) => item.text.startsWith(name));
}

function moveButton(screen: Screen) {
  return screen.byTag("button").find((button) => button.text === tr.folders.picker.confirm);
}

describe("FolderPickerDialog", () => {
  test("a document sees the root and every folder as a tree, its own folder marked", async () => {
    const screen = await open({ kind: "document", document: OFFER });

    expect(screen.text()).toContain("Move Offer 2026");
    expect(targets(screen)).toEqual([
      tr.title,
      "Archive",
      "Sales",
      `Offers${tr.folders.picker.current}`,
      "Signed",
    ]);
    expect(option(screen, "Offers")?.attribute("aria-checked")).toBe("true");
    expect(moveButton(screen)?.disabled).toBe(true);
  });

  test("a document moves to the folder picked, and the dialog closes", async () => {
    const screen = await open({ kind: "document", document: OFFER });

    await option(screen, "Archive")?.click();
    expect(moveButton(screen)?.disabled).toBe(false);
    await moveButton(screen)?.click();

    expect(assigned).toEqual([{ documentId: "d-1", data: { folderId: "f-archive" } }]);
    expect(moved).toEqual([]);
    expect(closed).toBe(1);
  });

  test("a document moves to the root as folder null", async () => {
    const screen = await open({ kind: "document", document: OFFER });

    await option(screen, tr.title)?.click();
    await moveButton(screen)?.click();

    expect(assigned).toEqual([{ documentId: "d-1", data: { folderId: null } }]);
  });

  test("a folder does not see itself or its subtree, and its parent is marked", async () => {
    const screen = await open({ kind: "folder", folder: OFFERS });

    expect(screen.text()).toContain("Move Offers");
    expect(targets(screen)).toEqual([tr.title, "Archive", `Sales${tr.folders.picker.current}`]);
    expect(moveButton(screen)?.disabled).toBe(true);
  });

  test("a folder moves under the folder picked", async () => {
    const screen = await open({ kind: "folder", folder: OFFERS });

    await option(screen, "Archive")?.click();
    await moveButton(screen)?.click();

    expect(moved).toEqual([{ folderId: "f-offers", data: { parentId: "f-archive" } }]);
    expect(assigned).toEqual([]);
    expect(closed).toBe(1);
  });

  test("a root folder's current place is the root", async () => {
    const screen = await open({ kind: "folder", folder: SALES });

    expect(targets(screen)).toEqual([`${tr.title}${tr.folders.picker.current}`, "Archive"]);
    expect(option(screen, tr.title)?.attribute("aria-checked")).toBe("true");
  });

  test("the folder list loading and failing show their states", async () => {
    folders = { isError: false, error: null };
    const loading = await open({ kind: "document", document: OFFER });
    expect(loading.byAttribute("aria-label", tr.folders.picker.loading)).toHaveLength(1);
    expect(moveButton(loading)).toBeUndefined();
    await cleanup();

    folders = { isError: true, error: new Error("offline") };
    const failed = await open({ kind: "document", document: OFFER });
    expect(failed.text()).toContain(tr.folders.picker.loadError);
    expect(moveButton(failed)).toBeUndefined();
  });
});
