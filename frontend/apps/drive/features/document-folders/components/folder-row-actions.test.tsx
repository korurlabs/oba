import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { DocumentFolder } from "../schemas";
import type { DocumentListItem } from "@oba/shared/features/documents/schemas";
import type { FolderFormDialogProps } from "./folder-form-dialog";
import type { FolderPickerDialogProps } from "./folder-picker-dialog";
import type { FolderDeleteDialogProps } from "./folder-delete-dialog";

// The menu is a Radix portal that needs a browser, so its items render in
// place and an item is pressed through its onSelect. The folder dialog and
// the picker and the delete dialog are stand-ins that keep the props they were last rendered with.
let dialog: FolderFormDialogProps | null;
let picker: FolderPickerDialogProps | null;
let deleting: FolderDeleteDialogProps | null;
const pushed: string[] = [];
const downloaded: string[] = [];

const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualMenu = { ...(await import("@oba/ui/sky/dropdown-menu")) };
const actualDialog = { ...(await import("./folder-form-dialog")) };
const actualPicker = { ...(await import("./folder-picker-dialog")) };
const actualDelete = { ...(await import("./folder-delete-dialog")) };
const actualDocuments = { ...(await import("@oba/shared/features/documents/hooks/use-documents")) };
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  useRouter: () => ({ push: (href: string) => pushed.push(href) }),
}));
mock.module("@oba/ui/sky/dropdown-menu", () => ({
  ...actualMenu,
  DropdownMenu: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DropdownMenuTrigger: ({ children }: { children: ReactNode }) => <>{children}</>,
  DropdownMenuContent: ({ children }: { children: ReactNode }) => <ul>{children}</ul>,
  DropdownMenuItem: ({ children, onSelect }: { children: ReactNode; onSelect?: () => void }) => (
    <li onClick={() => onSelect?.()}>{children}</li>
  ),
}));
mock.module("@oba/shared/features/documents/hooks/use-documents", () => ({
  ...actualDocuments,
  useDownloadDocumentFile: () => (documentId: string) => {
    downloaded.push(documentId);
    return Promise.resolve();
  },
}));
mock.module("./folder-form-dialog", () => ({
  ...actualDialog,
  FolderFormDialog: (props: FolderFormDialogProps) => {
    dialog = props;
    return null;
  },
}));
mock.module("./folder-picker-dialog", () => ({
  ...actualPicker,
  FolderPickerDialog: (props: FolderPickerDialogProps) => {
    picker = props;
    return null;
  },
}));
mock.module("./folder-delete-dialog", () => ({
  ...actualDelete,
  FolderDeleteDialog: (props: FolderDeleteDialogProps) => {
    deleting = props;
    return null;
  },
}));
afterAll(() => {
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@oba/ui/sky/dropdown-menu", () => actualMenu);
  mock.module("./folder-form-dialog", () => actualDialog);
  mock.module("./folder-picker-dialog", () => actualPicker);
  mock.module("./folder-delete-dialog", () => actualDelete);
  mock.module("@oba/shared/features/documents/hooks/use-documents", () => actualDocuments);
});
afterEach(cleanup);
beforeEach(() => {
  dialog = null;
  picker = null;
  deleting = null;
  pushed.length = 0;
  downloaded.length = 0;
});

const { FolderRowActions } = await import("./folder-row-actions");
const { DocumentRowActions } = await import("./document-row-actions");

const tr = en.documents;

function render(element: ReactNode): Promise<Screen> {
  return renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {element}
    </NextIntlClientProvider>
  );
}

const SALES: DocumentFolder = {
  id: "f-sales",
  parentId: null,
  name: "Sales",
  documentCount: 2,
  updatedBy: { id: "user-1", displayName: "Merthan Tukus" },
  updatedAt: "2026-12-01T09:00:00Z",
};

describe("FolderRowActions", () => {
  test("Rename opens the folder dialog on that folder", async () => {
    const folder = SALES;
    const screen = await render(<FolderRowActions folder={folder} />);
    expect(screen.byAttribute("aria-label", "Actions for Sales")).toHaveLength(1);

    await screen.byText(tr.folders.actions.rename)?.click();

    expect(dialog).toMatchObject({ open: true, folder });
  });

  test("Move opens the picker on that folder", async () => {
    const screen = await render(<FolderRowActions folder={SALES} />);
    expect(picker).toMatchObject({ open: false });

    await screen.byText(tr.folders.actions.move)?.click();

    expect(picker).toMatchObject({ open: true, target: { kind: "folder", folder: SALES } });
  });

  test("Delete opens the delete dialog on that folder", async () => {
    const screen = await render(<FolderRowActions folder={SALES} />);
    expect(deleting).toMatchObject({ open: false });

    await screen.byText(tr.folders.actions.delete)?.click();

    expect(deleting).toMatchObject({ open: true, folder: SALES });
  });
});

describe("DocumentRowActions", () => {
  test("Move to folder opens the picker on that document", async () => {
    const document = {
      id: "d-1",
      title: "Offer 2026",
      folderId: null,
      kind: "HTML",
    } as DocumentListItem;
    const screen = await render(<DocumentRowActions document={document} />);
    expect(screen.byAttribute("aria-label", "Actions for Offer 2026")).toHaveLength(1);
    expect(screen.text()).not.toContain(tr.folders.actions.openDetails);
    expect(screen.text()).not.toContain(tr.detail.downloadFile);

    await screen.byText(tr.folders.actions.moveToFolder)?.click();

    expect(picker).toMatchObject({ open: true, target: { kind: "document", document } });
  });

  test("a stored file offers its page and its download", async () => {
    const document = {
      id: "d-2",
      title: "Offerte.docx",
      folderId: null,
      kind: "FILE",
    } as DocumentListItem;
    const screen = await render(<DocumentRowActions document={document} />);

    await screen.byText(tr.folders.actions.openDetails)?.click();
    await screen.byText(tr.detail.downloadFile)?.click();

    expect(pushed).toEqual(["/documents/d-2"]);
    expect(downloaded).toEqual(["d-2"]);
  });
});
