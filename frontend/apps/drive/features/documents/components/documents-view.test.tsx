import {
  afterAll,
  afterEach,
  beforeEach,
  describe,
  expect,
  mock,
  setSystemTime,
  test,
} from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { DocumentFolder } from "@/features/document-folders/schemas";
import type { DocumentFilterParams } from "../lib/document-filters";
import type { DocumentListItem } from "@oba/shared/features/documents/schemas";

// The library page with real columns, table, breadcrumb, menus and messages.
// The queries, the URL state, the router and the dialogs are stand-ins; the
// menus are Radix portals that need a browser, so their items render in place
// and an item is pressed through its onSelect.
type Query = { data?: { data: unknown[] }; isError: boolean; error: unknown };

let filters: DocumentFilterParams;
let documents: Query;
let folders: Query;
const filterUpdates: unknown[][] = [];
const pushed: string[] = [];
const downloaded: string[] = [];
/** The props the create dialog was last rendered with. */
let createDialog: { open: boolean; folderId: string | null } | null = null;
/** Whether the user holds Otak, which picking a relation needs. */
let canReadRelations = true;

const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualDocuments = { ...(await import("@oba/shared/features/documents/hooks/use-documents")) };
const actualFolders = {
  ...(await import("@/features/document-folders/hooks/use-document-folders")),
};
const actualFilterParams = { ...(await import("../hooks/use-document-filter-params")) };
const actualLegalEntities = {
  ...(await import("@oba/shared/features/documents/hooks/use-legal-entities")),
};
const actualRelationOptions = { ...(await import("../hooks/use-relation-options")) };
const actualRelationAccess = {
  ...(await import("@/features/relations/hooks/use-can-read-relations")),
};
const actualUpload = { ...(await import("../hooks/use-upload-document-files")) };
const actualCreateDialog = { ...(await import("./document-create-dialog")) };
const actualFolderForm = {
  ...(await import("@/features/document-folders/components/folder-form-dialog")),
};
const actualFolderPicker = {
  ...(await import("@/features/document-folders/components/folder-picker-dialog")),
};
const actualFolderDelete = {
  ...(await import("@/features/document-folders/components/folder-delete-dialog")),
};
const actualMenu = { ...(await import("@oba/ui/sky/dropdown-menu")) };

const query = (state: Query) => ({
  ...state,
  isFetching: false,
  isPlaceholderData: false,
  refetch: () => Promise.resolve(),
});

mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ href, title, children }: { href: string; title?: string; children: ReactNode }) => (
    <a href={href} title={title}>
      {children}
    </a>
  ),
  usePathname: () => "/documents",
  useRouter: () => ({ push: (href: string) => pushed.push(href), replace: () => undefined }),
}));
mock.module("@oba/shared/features/documents/hooks/use-documents", () => ({
  ...actualDocuments,
  useDocuments: () => query(documents),
  useDownloadDocumentFile: () => (documentId: string) => {
    downloaded.push(documentId);
    return Promise.resolve();
  },
}));
mock.module("@/features/document-folders/hooks/use-document-folders", () => ({
  ...actualFolders,
  useDocumentFolders: () => query(folders),
  // The drag and drop moves through these; the moves themselves are covered by the drop rules.
  useMoveDocumentFolder: () => ({ mutate: () => undefined, isPending: false }),
  useAssignDocumentFolder: () => ({ mutate: () => undefined, isPending: false }),
}));
mock.module("../hooks/use-document-filter-params", () => ({
  ...actualFilterParams,
  useDocumentFilterParams: () => [
    filters,
    (...update: unknown[]) => {
      filterUpdates.push(update);
      return Promise.resolve();
    },
  ],
}));
mock.module("@oba/shared/features/documents/hooks/use-legal-entities", () => ({
  ...actualLegalEntities,
  useLegalEntities: () => ({ data: { data: [] }, isPending: false, isError: false }),
}));
mock.module("../hooks/use-relation-options", () => ({
  ...actualRelationOptions,
  useRelationOptions: () => ({
    options: [],
    isLoading: false,
    onSearchChange: () => undefined,
    error: null,
  }),
}));
mock.module("@/features/relations/hooks/use-can-read-relations", () => ({
  ...actualRelationAccess,
  useCanReadRelations: () => canReadRelations,
}));
mock.module("../hooks/use-upload-document-files", () => ({
  ...actualUpload,
  useUploadDocumentFiles: () => ({
    items: [],
    isUploading: false,
    start: () => Promise.resolve(),
    clear: () => undefined,
  }),
}));
mock.module("./document-create-dialog", () => ({
  ...actualCreateDialog,
  DocumentCreateDialog: (props: { open: boolean; folderId: string | null }) => {
    createDialog = props;
    return null;
  },
}));
mock.module("@/features/document-folders/components/folder-form-dialog", () => ({
  ...actualFolderForm,
  FolderFormDialog: () => null,
}));
mock.module("@/features/document-folders/components/folder-picker-dialog", () => ({
  ...actualFolderPicker,
  FolderPickerDialog: () => null,
}));
mock.module("@/features/document-folders/components/folder-delete-dialog", () => ({
  ...actualFolderDelete,
  FolderDeleteDialog: () => null,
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

afterAll(() => {
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@oba/shared/features/documents/hooks/use-documents", () => actualDocuments);
  mock.module("@/features/document-folders/hooks/use-document-folders", () => actualFolders);
  mock.module("../hooks/use-document-filter-params", () => actualFilterParams);
  mock.module("@oba/shared/features/documents/hooks/use-legal-entities", () => actualLegalEntities);
  mock.module("../hooks/use-relation-options", () => actualRelationOptions);
  mock.module("@/features/relations/hooks/use-can-read-relations", () => actualRelationAccess);
  mock.module("../hooks/use-upload-document-files", () => actualUpload);
  mock.module("./document-create-dialog", () => actualCreateDialog);
  mock.module("@/features/document-folders/components/folder-form-dialog", () => actualFolderForm);
  mock.module(
    "@/features/document-folders/components/folder-picker-dialog",
    () => actualFolderPicker
  );
  mock.module(
    "@/features/document-folders/components/folder-delete-dialog",
    () => actualFolderDelete
  );
  mock.module("@oba/ui/sky/dropdown-menu", () => actualMenu);
});

const { DocumentsView } = await import("./documents-view");
const { LibraryActionsProvider } = await import("./library-actions");

const tr = en.documents;

function folder(id: string, name: string, parentId: string | null, count = 0): DocumentFolder {
  return {
    id,
    parentId,
    name,
    documentCount: count,
    updatedBy: { id: "user-1", displayName: "Merthan Tukus" },
    updatedAt: "2026-12-01T09:00:00Z",
  };
}

const OFFER: DocumentListItem = {
  id: "d-1",
  title: "Offer 2026",
  type: "PROPOSAL",
  language: "EN",
  entityType: "RELATION",
  entityId: "rel-1",
  relationId: "rel-1",
  relationName: "Acme BV",
  legalEntityId: "le-1",
  legalEntityShortName: "Korur",
  templateId: null,
  folderId: null,
  ready: true,
  snapshotCount: 4,
  updatedBy: null,
  updatedAt: "2026-12-02T09:00:00Z",
  createdAt: "2026-12-01T09:00:00Z",
  kind: "HTML",
  fileName: null,
  contentType: null,
  fileSize: null,
  sourceModifiedAt: null,
  sourceModifiedBy: null,
};

/** A file imported from another library: no relation, legal entity, type or language. */
const IMPORTED_FILE: DocumentListItem = {
  ...OFFER,
  id: "d-2",
  title: "Prijslijst.xlsx",
  type: null,
  language: null,
  entityType: null,
  entityId: null,
  relationId: null,
  relationName: null,
  legalEntityId: null,
  legalEntityShortName: null,
  ready: false,
  snapshotCount: 0,
  kind: "FILE",
  fileName: "Prijslijst.xlsx",
  contentType: "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
  fileSize: 48213,
  sourceModifiedAt: "2025-03-02T14:10:00Z",
  sourceModifiedBy: "Jan de Vries",
  updatedBy: { id: "user-2", displayName: "Jan de Vries" },
};

const FOLDERS = [folder("f-sales", "Sales", null, 3), folder("f-offers", "Offers", "f-sales")];

beforeEach(() => {
  // The rows' changes fall in this year, so they read as "Dec 1" without the year.
  setSystemTime(new Date("2026-12-17T12:00:00Z"));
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
  documents = {
    data: { data: [OFFER] },
    isError: false,
    error: null,
  };
  folders = { data: { data: FOLDERS }, isError: false, error: null };
  filterUpdates.length = 0;
  pushed.length = 0;
  downloaded.length = 0;
  createDialog = null;
  canReadRelations = true;
});

afterEach(async () => {
  setSystemTime();
  await cleanup();
});

function render(timeZone = "UTC"): Promise<Screen> {
  return renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone={timeZone}>
      <LibraryActionsProvider>
        <DocumentsView />
      </LibraryActionsProvider>
    </NextIntlClientProvider>
  );
}

/** The rows of the files, without the header and the period headings. */
function fileRows(screen: Screen) {
  return screen.byTag("tr").filter((row) => row.text.includes(tr.folders.actions.moveToFolder));
}

/** The body rows of the table, as their text. */
function rowTexts(screen: Screen): string[] {
  return fileRows(screen).map((row) => row.text);
}

/** The card of a folder, as its text. */
function cardText(screen: Screen, name: string): string {
  return (
    screen
      .byTag("li")
      .map((item) => item.text)
      .find((text) => text.startsWith(name)) ?? ""
  );
}

describe("DocumentsView", () => {
  test("the folders stand as cards above the files, each with what it holds", async () => {
    const screen = await render();

    expect(rowTexts(screen)).toHaveLength(1);
    // Sales holds the folder Offers and three files of its own.
    expect(cardText(screen, "Sales")).toContain("1 folder, 3 files");
    expect(screen.byText("Sales")?.attribute("href")).toBe("/documents?folder=f-sales");
    expect(rowTexts(screen)[0]).toContain("Offer 2026");
    expect(rowTexts(screen)[0]).toContain("Acme BV");
    expect(screen.byTag("h1")[0]?.text).toBe(tr.title);
    expect(screen.byAttribute("aria-label", tr.folders.breadcrumb)).toHaveLength(0);
  });

  test("the table shows the name, owner, type and last change, and leaves language and size to the page", async () => {
    documents = { data: { data: [OFFER, IMPORTED_FILE] }, isError: false, error: null };
    const screen = await render();

    const headers = screen.byTag("thead")[0]?.text ?? "";
    expect(headers).toBe(
      [
        tr.columns.title,
        tr.columns.relation,
        tr.columns.legalEntity,
        tr.columns.type,
        tr.columns.updatedAt,
        tr.columns.updatedBy,
        tr.columns.actions,
      ].join("")
    );
    // The offer is in English; the file is 47.1 KB.
    expect(rowTexts(screen)[0]).not.toContain("English");
    expect(rowTexts(screen)[1]).not.toContain("47.1 KB");
  });

  test("a file shows who changed it last as initials and a short name, with full names on hover", async () => {
    documents = { data: { data: [OFFER, IMPORTED_FILE] }, isError: false, error: null };
    const screen = await render();

    expect(rowTexts(screen)[1]).toContain("JD");
    expect(rowTexts(screen)[1]).toContain("Jan V.");
    expect(rowTexts(screen)[1]).not.toContain("Jan de Vries");
    expect(screen.byAttribute("title", "Jan de Vries")).toHaveLength(1);
    expect(screen.byAttribute("title", "Offer 2026")).toHaveLength(1);
    expect(screen.byAttribute("title", "Prijslijst.xlsx")).toHaveLength(1);
  });

  test("the files are grouped by when they last changed", async () => {
    const older = { ...IMPORTED_FILE, updatedAt: "2026-11-20T09:00:00Z" };
    const recent = { ...OFFER, id: "d-0", updatedAt: "2026-12-16T09:00:00Z" };
    documents = { data: { data: [recent, OFFER, older] }, isError: false, error: null };
    const screen = await render();

    const headings = screen.byAttribute("scope", "rowgroup").map((heading) => heading.text);
    expect(headings).toEqual([tr.periods.thisWeek, "Earlier in December", "November"]);
  });

  test("a month of an earlier year names its year, as the viewer's calendar has it", async () => {
    // Already January in Istanbul, while it is still December in UTC.
    setSystemTime(new Date("2026-12-31T22:30:00Z"));
    documents.data = {
      data: [
        { ...OFFER, updatedAt: "2026-12-04T09:00:00Z" },
        { ...IMPORTED_FILE, updatedAt: "2026-10-31T21:30:00Z" },
      ],
    };
    const screen = await render("Europe/Istanbul");

    const headings = screen.byAttribute("scope", "rowgroup").map((heading) => heading.text);
    expect(headings).toEqual(["December 2026", "November 2026"]);
  });

  test("a name that opens a page is a link, one that downloads a button", async () => {
    const pdf = { ...IMPORTED_FILE, id: "d-3", title: "Scan.pdf", fileName: "Scan.pdf" };
    documents.data = { data: [OFFER, IMPORTED_FILE, pdf] };
    const screen = await render();

    expect(screen.byText("Offer 2026")?.attribute("href")).toBe("/documents/d-1");
    expect(screen.byText("Prijslijst.xlsx")?.attribute("href")).toBe("/documents/d-2/edit");
    expect(screen.byText("Scan.pdf")?.attribute("type")).toBe("button");
  });

  test("a change shows its exact time on hover, and one nobody is recorded for a dash", async () => {
    const screen = await render();

    expect(screen.byAttribute("title", "Dec 2, 2026, 09:00")).toHaveLength(1);
    expect(screen.byAttribute("title", tr.modified.unknownEditor)).toHaveLength(1);
  });

  test("a click on a document written in the app opens its page", async () => {
    const screen = await render();

    await fileRows(screen)[0]?.click();

    expect(pushed).toEqual(["/documents/d-1"]);
  });

  test("an open folder shows its name as title, the way back and its own subfolders", async () => {
    filters = { ...filters, folder: "f-sales" };
    const screen = await render();

    expect(screen.byTag("h1")[0]?.text).toBe("Sales");
    expect(screen.byAttribute("aria-label", tr.folders.breadcrumb)).toHaveLength(1);
    expect(screen.byText(tr.title)?.attribute("href")).toBe("/documents");
    expect(screen.byText("Offers")?.attribute("href")).toBe("/documents?folder=f-offers");
  });

  test("the recent view lists documents of every folder, without folders or a place to upload to", async () => {
    filters = { ...filters, view: "recent" };
    const screen = await render();

    expect(screen.byTag("h1")[0]?.text).toBe(tr.recentTitle);
    expect(rowTexts(screen)).toHaveLength(1);
    expect(rowTexts(screen)[0]).toContain("Offer 2026");
    expect(screen.byText(tr.upload.button)?.disabled).toBe(true);
  });

  test("an empty folder says so", async () => {
    filters = { ...filters, folder: "f-offers" };
    documents = { data: { data: [] }, isError: false, error: null };
    const screen = await render();

    expect(screen.text()).toContain(tr.folders.empty);
    expect(screen.text()).not.toContain(tr.empty);
  });

  test("the empty folder's New document creates the document in that folder", async () => {
    filters = { ...filters, folder: "f-offers" };
    documents = { data: { data: [] }, isError: false, error: null };
    const screen = await render();

    await screen.byText(tr.new)?.click();

    expect(createDialog).toMatchObject({ open: true, folderId: "f-offers" });
  });

  test("without Otak access New offers only a folder and the upload stays", async () => {
    canReadRelations = false;
    const screen = await render();

    // A new document belongs to a relation, which only Otak members can pick.
    expect(screen.byText(tr.new)).toBeNull();
    expect(screen.text()).toContain(tr.folders.newFolder);
    expect(createDialog).toBeNull();
    expect(screen.byText(tr.upload.button)?.disabled).toBe(false);
    expect(rowTexts(screen).some((row) => row.includes("Offer 2026"))).toBe(true);
  });

  test("a folder card offers Rename, Move and Delete, a document row Move to folder", async () => {
    const screen = await render();

    const menus = screen.byAttribute("aria-label", "Actions for Sales");
    expect(menus).toHaveLength(1);
    expect(screen.byAttribute("aria-label", "Actions for Offer 2026")).toHaveLength(1);
    const card = cardText(screen, "Sales");
    expect(card).toContain(tr.folders.actions.rename);
    expect(card).toContain(tr.folders.actions.delete);
    expect(card).not.toContain(tr.folders.actions.moveToFolder);
    expect(rowTexts(screen)[0]).not.toContain(tr.folders.actions.rename);
  });

  test("a stored Word or Excel file opens in the editor on a click", async () => {
    documents = { data: { data: [OFFER, IMPORTED_FILE] }, isError: false, error: null };
    const screen = await render();

    const fileRow = rowTexts(screen)[1];
    expect(fileRow).toContain("Prijslijst.xlsx");
    expect(fileRow).not.toContain(tr.noRelation);
    expect(fileRow).toContain(tr.folders.actions.openDetails);
    expect(rowTexts(screen)[0]).not.toContain(tr.folders.actions.openDetails);

    await fileRows(screen)[1]?.click();

    expect(pushed).toEqual(["/documents/d-2/edit"]);
    expect(downloaded).toEqual([]);
  });

  test("a stored file the editor does not open downloads on a click", async () => {
    const pdf: DocumentListItem = {
      ...IMPORTED_FILE,
      title: "Contract.pdf",
      fileName: "Contract.pdf",
      contentType: "application/pdf",
    };
    documents = { data: { data: [OFFER, pdf] }, isError: false, error: null };
    const screen = await render();

    await fileRows(screen)[1]?.click();
    await screen.byText("Contract.pdf")?.click();

    expect(downloaded).toEqual(["d-2", "d-2"]);
    expect(pushed).toEqual([]);
  });

  test("a folder the list does not hold shows the not-found state with a link to the root", async () => {
    filters = { ...filters, folder: "f-gone" };
    const screen = await render();

    expect(screen.text()).toContain(tr.folders.notFoundTitle);
    expect(screen.byText(tr.folders.backToRoot)?.attribute("href")).toBe("/documents");
    expect(screen.byTag("table")).toHaveLength(0);
  });

  test("a folder the server does not know shows the not-found state before the folders load", async () => {
    filters = { ...filters, folder: "f-foreign" };
    folders = { isError: false, error: null };
    documents = {
      isError: true,
      error: new ApiError("not found", { status: 404, code: "DOC_NOT_003" }),
    };
    const screen = await render();

    expect(screen.text()).toContain(tr.folders.notFoundTitle);
  });

  test("a failed folder list shows the load error", async () => {
    folders = { isError: true, error: new Error("Network Error") };
    const screen = await render();

    expect(screen.text()).toContain(tr.loadError);
    expect(screen.byTag("table")).toHaveLength(0);
  });
});
