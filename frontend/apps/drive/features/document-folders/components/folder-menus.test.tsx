import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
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

const { DocumentNewMenu } = await import("./document-new-menu");

const tr = en.documents;

function render(element: ReactNode): Promise<Screen> {
  return renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {element}
    </NextIntlClientProvider>
  );
}

describe("DocumentNewMenu", () => {
  test("New folder opens the folder dialog under the open folder", async () => {
    const screen = await render(<DocumentNewMenu folderId="f-sales" onNewDocument={() => {}} />);
    expect(screen.byTag("button")[0]?.text).toContain(tr.folders.newMenu);
    expect(dialog).toMatchObject({ open: false, parentId: "f-sales" });

    await screen.byText(tr.folders.newFolder)?.click();

    expect(dialog).toMatchObject({ open: true, parentId: "f-sales" });
    expect(dialog?.folder).toBeUndefined();
  });

  test("New document asks for the new document dialog", async () => {
    let asked = 0;
    const screen = await render(
      <DocumentNewMenu folderId={null} onNewDocument={() => (asked += 1)} />
    );

    await screen.byText(tr.new)?.click();

    expect(asked).toBe(1);
    expect(dialog?.open).toBe(false);
  });
});
