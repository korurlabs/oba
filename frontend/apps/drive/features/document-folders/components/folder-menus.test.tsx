import { afterAll, afterEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";

// The menu is a Radix portal that needs a browser, so its items render in
// place and an item is pressed through its onSelect.

const actualMenu = { ...(await import("@oba/ui/sky/dropdown-menu")) };
mock.module("@oba/ui/sky/dropdown-menu", () => ({
  ...actualMenu,
  DropdownMenu: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DropdownMenuTrigger: ({ children }: { children: ReactNode }) => <>{children}</>,
  DropdownMenuContent: ({ children }: { children: ReactNode }) => <ul>{children}</ul>,
  DropdownMenuItem: ({ children, onSelect }: { children: ReactNode; onSelect?: () => void }) => (
    <li onClick={() => onSelect?.()}>{children}</li>
  ),
}));
afterAll(() => {
  mock.module("@oba/ui/sky/dropdown-menu", () => actualMenu);
});
afterEach(cleanup);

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
  test("New folder asks for the new folder dialog", async () => {
    let asked = 0;
    const screen = await render(
      <DocumentNewMenu onNewFolder={() => (asked += 1)} onNewDocument={() => {}} />
    );
    expect(screen.byTag("button")[0]?.text).toContain(tr.folders.newMenu);

    await screen.byText(tr.folders.newFolder)?.click();

    expect(asked).toBe(1);
  });

  test("New document asks for the new document dialog", async () => {
    let asked = 0;
    const screen = await render(
      <DocumentNewMenu onNewFolder={() => {}} onNewDocument={() => (asked += 1)} />
    );

    await screen.byText(tr.new)?.click();

    expect(asked).toBe(1);
  });
});
