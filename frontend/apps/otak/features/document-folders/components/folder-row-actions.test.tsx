import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { DocumentFolder } from "../schemas";
import type { FolderFormDialogProps } from "./folder-form-dialog";

// The menu is a Radix portal that needs a browser, so its items render in
// place and an item is pressed through its onSelect. The folder dialog is a
// stand-in that keeps the props it was last rendered with.
let dialog: FolderFormDialogProps | null;

const actualMenu = { ...(await import("@oba/ui/sky/dropdown-menu")) };
const actualDialog = { ...(await import("./folder-form-dialog")) };
mock.module("@oba/ui/sky/dropdown-menu", () => ({
  ...actualMenu,
  DropdownMenu: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DropdownMenuTrigger: ({ children }: { children: ReactNode }) => <>{children}</>,
  DropdownMenuContent: ({ children }: { children: ReactNode }) => <ul>{children}</ul>,
  DropdownMenuItem: ({ children, onSelect }: { children: ReactNode; onSelect?: () => void }) => (
    <li onClick={() => onSelect?.()}>{children}</li>
  ),
}));
mock.module("./folder-form-dialog", () => ({
  ...actualDialog,
  FolderFormDialog: (props: FolderFormDialogProps) => {
    dialog = props;
    return null;
  },
}));
afterAll(() => {
  mock.module("@oba/ui/sky/dropdown-menu", () => actualMenu);
  mock.module("./folder-form-dialog", () => actualDialog);
});
afterEach(cleanup);
beforeEach(() => {
  dialog = null;
});

const { FolderRowActions } = await import("./folder-row-actions");

const tr = en.documents;

function render(element: ReactNode): Promise<Screen> {
  return renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {element}
    </NextIntlClientProvider>
  );
}

describe("FolderRowActions", () => {
  test("Rename opens the folder dialog on that folder", async () => {
    const folder: DocumentFolder = {
      id: "f-sales",
      parentId: null,
      name: "Sales",
      documentCount: 2,
      updatedBy: { id: "user-1", displayName: "Merthan Tukus" },
      updatedAt: "2026-12-01T09:00:00Z",
    };
    const screen = await render(<FolderRowActions folder={folder} />);
    expect(screen.byAttribute("aria-label", "Actions for Sales")).toHaveLength(1);

    await screen.byText(tr.folders.actions.rename)?.click();

    expect(dialog).toMatchObject({ open: true, folder });
  });
});
