import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ComponentProps, ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import { SidebarProvider } from "@oba/ui/sky/sidebar";
import en from "@/locales/en.json";
import type { DocumentFolder } from "@/features/document-folders/schemas";
import type { LibraryActions } from "@/features/documents/components/library-actions";
import type { DocumentFilterParams } from "@/features/documents/lib/document-filters";

// The panel with its real links, folder tree and texts. The folders, the URL
// state and the create actions are stand-ins, and the New menu, a Radix portal
// that needs a browser, renders its items in place.
let pathname: string;
let filters: DocumentFilterParams;
let folders: {
  data?: { data: DocumentFolder[] };
  isError: boolean;
  isFetching?: boolean;
  refetch?: () => Promise<void>;
};
let actions: LibraryActions;
const started: string[] = [];

const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualFolders = {
  ...(await import("@/features/document-folders/hooks/use-document-folders")),
};
const actualFilterParams = {
  ...(await import("@/features/documents/hooks/use-document-filter-params")),
};
const actualActions = { ...(await import("@/features/documents/components/library-actions")) };
const actualMenu = { ...(await import("@oba/ui/sky/dropdown-menu")) };

mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: (props: ComponentProps<"a">) => <a {...props} />,
  usePathname: () => pathname,
}));
mock.module("@/features/document-folders/hooks/use-document-folders", () => ({
  ...actualFolders,
  useDocumentFolders: () => folders,
}));
mock.module("@/features/documents/hooks/use-document-filter-params", () => ({
  ...actualFilterParams,
  useDocumentFilterParams: () => [filters, () => Promise.resolve()],
}));
mock.module("@/features/documents/components/library-actions", () => ({
  ...actualActions,
  useLibraryActions: () => actions,
}));
mock.module("@oba/ui/sky/dropdown-menu", () => ({
  ...actualMenu,
  DropdownMenu: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DropdownMenuTrigger: ({ children }: { children: ReactNode }) => <>{children}</>,
  DropdownMenuContent: ({ children }: { children: ReactNode }) => <ul>{children}</ul>,
  DropdownMenuSeparator: () => null,
  DropdownMenuItem: ({
    children,
    disabled,
    onSelect,
  }: {
    children: ReactNode;
    disabled?: boolean;
    onSelect?: () => void;
  }) => (
    <li data-item="" aria-disabled={disabled ?? false} onClick={() => onSelect?.()}>
      {children}
    </li>
  ),
}));
afterAll(() => {
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@/features/document-folders/hooks/use-document-folders", () => actualFolders);
  mock.module("@/features/documents/hooks/use-document-filter-params", () => actualFilterParams);
  mock.module("@/features/documents/components/library-actions", () => actualActions);
  mock.module("@oba/ui/sky/dropdown-menu", () => actualMenu);
});
afterEach(cleanup);

const { LibraryPanel } = await import("./library-panel");
const tr = en.sidebar;

function folder(id: string, name: string, parentId: string | null, count = 0): DocumentFolder {
  return {
    id,
    parentId,
    name,
    documentCount: count,
    updatedBy: { id: "user-1", displayName: "Sam Reader" },
    updatedAt: "2026-12-01T09:00:00Z",
  };
}

beforeEach(() => {
  pathname = "/documents";
  filters = {
    view: null,
    folder: null,
    search: null,
    relation: null,
    legalEntity: null,
    language: null,
    type: null,
    page: 1,
  };
  folders = {
    data: {
      data: [
        folder("f-sales", "Sales", null),
        folder("f-contracts", "Contracts", "f-sales", 12),
        folder("f-signed", "Signed", "f-contracts", 3),
        folder("f-legal", "Legal", null, 2),
      ],
    },
    isError: false,
  };
  started.length = 0;
  actions = {
    folderId: null,
    upload: { items: [], isUploading: false, start: () => Promise.resolve(), clear: () => {} },
    pickFiles: () => started.push("files"),
    uploadFiles: () => {},
    openNewFolder: () => started.push("folder"),
    newDocument: { href: "/documents/new", templatesHref: "/templates" },
  };
});

/** A new element each time, so that a render again reads the changed mocks. */
function panel() {
  return (
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <SidebarProvider>
        <LibraryPanel />
      </SidebarProvider>
    </NextIntlClientProvider>
  );
}

function render(): Promise<Screen> {
  return renderLive(panel());
}

/** The links of the panel marked as the page in view. */
function currentLinks(screen: Screen): (string | null | undefined)[] {
  return screen.byAttribute("aria-current", "page").map((link) => link.attribute("href"));
}

describe("LibraryPanel", () => {
  test("marks My files at the root of the library, and nothing else", async () => {
    expect(currentLinks(await render())).toEqual(["/documents"]);
  });

  test("marks Recent in the recent view, whatever folder the URL still names", async () => {
    filters = { ...filters, view: "recent", folder: "f-legal" };
    expect(currentLinks(await render())).toEqual(["/documents?view=recent"]);
  });

  test("marks the templates on their page", async () => {
    pathname = "/templates";
    expect(currentLinks(await render())).toEqual(["/templates"]);
  });

  test("shows the top folders folded, with the count of the files in them", async () => {
    const screen = await render();

    expect(screen.byText("Sales")).toBeDefined();
    expect(screen.text()).toContain("Legal2");
    expect(screen.text()).not.toContain("Contracts");
  });

  test("unfolds the way down to the open folder and marks it", async () => {
    filters = { ...filters, folder: "f-signed" };
    const screen = await render();

    expect(currentLinks(screen)).toEqual(["/documents?folder=f-signed"]);
    expect(screen.text()).toContain("Contracts12");
  });

  test("the arrow of a folder unfolds and folds it without opening it", async () => {
    const screen = await render();
    const arrow = () =>
      screen.byAttribute("aria-label", tr.showSubfolders.replace("{name}", "Sales"))[0];

    expect(arrow()?.attribute("aria-expanded")).toBe("false");
    await arrow()?.click();
    expect(arrow()?.attribute("aria-expanded")).toBe("true");
    expect(screen.text()).toContain("Contracts");
    await arrow()?.click();
    expect(screen.text()).not.toContain("Contracts");
  });

  test("opening a folder shows it inside one that was folded by hand, which can be folded again", async () => {
    const screen = await render();
    const arrow = () =>
      screen.byAttribute("aria-label", tr.showSubfolders.replace("{name}", "Sales"))[0];
    await arrow()?.click();
    await arrow()?.click();

    filters = { ...filters, folder: "f-sales" };
    await screen.rerender(panel());
    await arrow()?.click();
    expect(screen.text()).not.toContain("Contracts");

    filters = { ...filters, folder: "f-contracts" };
    await screen.rerender(panel());
    expect(currentLinks(screen)).toEqual(["/documents?folder=f-contracts"]);

    await arrow()?.click();
    expect(screen.text()).not.toContain("Contracts");
  });

  test("a folder unfolded by hand stays unfolded after a folder inside it was open", async () => {
    const screen = await render();
    await screen
      .byAttribute("aria-label", tr.showSubfolders.replace("{name}", "Sales"))[0]
      ?.click();

    filters = { ...filters, folder: "f-contracts" };
    await screen.rerender(panel());
    filters = { ...filters, folder: null, view: "recent" };
    await screen.rerender(panel());

    expect(screen.text()).toContain("Contracts");
  });

  test("says when the folders could not be loaded", async () => {
    folders = { isError: true };
    expect((await render()).text()).toContain(tr.foldersError);
  });

  test("folders that could not be loaded can be asked for again, once at a time", async () => {
    let asked = 0;
    const refetch = () => {
      asked += 1;
      return Promise.resolve();
    };
    folders = { isError: true, isFetching: false, refetch };
    await (await render()).byText(en.errors.tryAgain)?.click();
    expect(asked).toBe(1);
    await cleanup();

    folders = { isError: true, isFetching: true, refetch };
    expect((await render()).byText(en.errors.tryAgain)?.disabled).toBe(true);
  });

  test("says when there are no folders yet", async () => {
    folders = { data: { data: [] }, isError: false };
    expect((await render()).text()).toContain(tr.foldersEmpty);
  });

  test("New starts a folder, an upload or a document", async () => {
    const screen = await render();
    for (const item of screen.byAttribute("data-item", "")) await item.click();

    expect(started).toEqual(["folder", "files"]);
    expect(screen.byText(en.documents.new)?.attribute("href")).toBe("/documents/new");
  });

  test("without Otak access New offers no document", async () => {
    actions = { ...actions, newDocument: null };
    const screen = await render();

    expect(screen.byAttribute("data-item", "")).toHaveLength(2);
    expect(screen.text()).not.toContain(en.documents.new);
  });

  test("New puts nothing into a folder that no longer exists", async () => {
    const disabled = async () =>
      (await render()).byAttribute("aria-disabled", "true").map((item) => item.text);

    actions = { ...actions, folderId: "f-sales" };
    expect(await disabled()).toEqual([]);
    await cleanup();

    actions = { ...actions, folderId: "f-gone" };
    expect(await disabled()).toHaveLength(3);
  });
});
