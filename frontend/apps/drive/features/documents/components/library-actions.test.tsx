import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import type { FolderFormDialogProps } from "@/features/document-folders/components/folder-form-dialog";

// The route, the URL state, the upload and the dialogs are stand-ins; where
// each of them is sent is the provider's own work.
let pathname: string;
let canPickRelation: boolean;
let filters: { view: "recent" | null; folder: string | null; relation: string | null };
let folderDialog: FolderFormDialogProps | null;
const pushed: string[] = [];
const uploads: { names: string[]; folderId: string | null }[] = [];

const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualParams = { ...(await import("../hooks/use-document-filter-params")) };
const actualUpload = { ...(await import("../hooks/use-upload-document-files")) };
const actualAccess = { ...(await import("@/features/relations/hooks/use-can-read-relations")) };
const actualFolderForm = {
  ...(await import("@/features/document-folders/components/folder-form-dialog")),
};

mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  usePathname: () => pathname,
  useRouter: () => ({ push: (href: string) => pushed.push(href) }),
}));
mock.module("../hooks/use-document-filter-params", () => ({
  ...actualParams,
  useDocumentFilterParams: () => [filters, () => Promise.resolve()],
}));
mock.module("../hooks/use-upload-document-files", () => ({
  ...actualUpload,
  useUploadDocumentFiles: () => ({
    items: [],
    isUploading: false,
    clear: () => undefined,
    start: (files: File[], folderId: string | null) => {
      uploads.push({ names: files.map((file) => file.name), folderId });
      return Promise.resolve();
    },
  }),
}));
mock.module("@/features/relations/hooks/use-can-read-relations", () => ({
  ...actualAccess,
  useCanReadRelations: () => canPickRelation,
}));
mock.module("@/features/document-folders/components/folder-form-dialog", () => ({
  ...actualFolderForm,
  FolderFormDialog: (props: FolderFormDialogProps) => {
    folderDialog = props;
    return null;
  },
}));

afterAll(() => {
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("../hooks/use-document-filter-params", () => actualParams);
  mock.module("../hooks/use-upload-document-files", () => actualUpload);
  mock.module("@/features/relations/hooks/use-can-read-relations", () => actualAccess);
  mock.module("@/features/document-folders/components/folder-form-dialog", () => actualFolderForm);
});

const { LibraryActionsProvider, useLibraryActions } = await import("./library-actions");

function Probe() {
  const { openNewFolder, uploadFiles, newDocument } = useLibraryActions();
  return (
    <>
      <button type="button" onClick={openNewFolder}>
        folder
      </button>
      <button type="button" onClick={() => uploadFiles([new File(["a"], "dropped.pdf")])}>
        drop
      </button>
      {newDocument && <a href={newDocument.href}>document</a>}
    </>
  );
}

const render = () =>
  renderLive(
    <LibraryActionsProvider>
      <Probe />
    </LibraryActionsProvider>
  );

/** Picks files in the browser's file dialog, by the change event of the hidden field. */
async function pick(screen: Awaited<ReturnType<typeof render>>, names: string[]) {
  const files = names.map((name) => new File(["a"], name));
  await screen.byAttribute("type", "file")[0]?.change("", { files });
}

beforeEach(() => {
  pathname = "/documents";
  filters = { view: null, folder: "f-sales", relation: null };
  folderDialog = null;
  canPickRelation = false;
  pushed.length = 0;
  uploads.length = 0;
});
afterEach(cleanup);

describe("LibraryActionsProvider", () => {
  test("picked and dropped files go into the open folder, without leaving it", async () => {
    const screen = await render();

    await pick(screen, ["a.pdf", "b.pdf"]);
    await screen.byText("drop")?.click();

    expect(uploads).toEqual([
      { names: ["a.pdf", "b.pdf"], folderId: "f-sales" },
      { names: ["dropped.pdf"], folderId: "f-sales" },
    ]);
    expect(pushed).toEqual([]);
  });

  test("files picked in the recent view go to the root, also with a folder in the address", async () => {
    filters = { ...filters, view: "recent" };
    await pick(await render(), ["a.pdf"]);

    expect(uploads).toEqual([{ names: ["a.pdf"], folderId: null }]);
    expect(pushed).toEqual([]);
  });

  test("files picked on another page go to the root and open the library", async () => {
    // A folder in the address of another page is not an open folder.
    pathname = "/templates";
    await pick(await render(), ["a.pdf"]);

    expect(uploads).toEqual([{ names: ["a.pdf"], folderId: null }]);
    expect(pushed).toEqual(["/documents"]);
  });

  test("a closed file dialog starts nothing", async () => {
    pathname = "/templates";
    await pick(await render(), []);

    expect(uploads).toEqual([]);
    expect(pushed).toEqual([]);
  });

  test("a new folder is made in the open folder, and at the root from the recent view", async () => {
    const screen = await render();
    expect(folderDialog).toMatchObject({ open: false, parentId: "f-sales" });
    await screen.byText("folder")?.click();
    expect(folderDialog).toMatchObject({ open: true, parentId: "f-sales" });
    await cleanup();

    filters = { ...filters, view: "recent" };
    await (await render()).byText("folder")?.click();
    expect(folderDialog).toMatchObject({ open: true, parentId: null });
  });

  test("a new document goes into the open folder, for the relation the list is narrowed to", async () => {
    expect((await render()).byText("document")).toBeNull();
    await cleanup();

    canPickRelation = true;
    filters = { ...filters, relation: "rel-1" };
    const href = async () => (await render()).byText("document")?.attribute("href");
    expect(await href()).toBe("/documents/new?folder=f-sales&relation=rel-1");
    await cleanup();

    // The folder and the relation of the library's address mean nothing on another page.
    pathname = "/templates";
    expect(await href()).toBe("/documents/new");
  });
});
