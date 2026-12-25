import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { DocumentFolder } from "../schemas";

// The dialog shell needs a browser, so it renders in place while open. The
// form, its validation, the field errors and the messages are real; the
// folder mutations record what they are sent and answer as a test says.
type Handlers = { onSuccess: () => void; onError: (error: unknown) => void };

let sent: unknown[];
let closed: number;
let answer: (handlers: Handlers) => void;

const actualHooks = { ...(await import("../hooks/use-document-folders")) };
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
const mutation = () => ({
  isPending: false,
  mutate: (data: unknown, handlers: Handlers) => {
    sent.push(data);
    answer(handlers);
  },
});

mock.module("../hooks/use-document-folders", () => ({
  ...actualHooks,
  useCreateDocumentFolder: mutation,
  useRenameDocumentFolder: mutation,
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

const { FolderFormDialog } = await import("./folder-form-dialog");

const tr = en.documents;
const SALES: DocumentFolder = {
  id: "f-sales",
  parentId: null,
  name: "Sales",
  documentCount: 0,
  updatedBy: { id: "user-1", displayName: "Merthan Tukus" },
  updatedAt: "2026-12-01T09:00:00Z",
};

beforeEach(() => {
  sent = [];
  closed = 0;
  answer = (handlers) => handlers.onSuccess();
});

async function open(props: { folder?: DocumentFolder; parentId?: string | null }) {
  const screen = await renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <FolderFormDialog open onOpenChange={(next) => (closed += next ? 0 : 1)} {...props} />
    </NextIntlClientProvider>
  );
  await screen.settle();
  return screen;
}

async function saveName(screen: Screen, name: string): Promise<void> {
  await screen.byAttribute("name", "name")[0]?.change(name);
  await screen.byTag("form")[0]?.submit();
  await screen.settle();
}

describe("FolderFormDialog", () => {
  test("creates a folder, trimmed, under the open folder and closes", async () => {
    const screen = await open({ parentId: "f-sales" });
    expect(screen.byTag("h2")[0]?.text).toBe(tr.folders.form.createTitle);

    await saveName(screen, "  Offers ");

    expect(sent).toEqual([{ name: "Offers", parentId: "f-sales" }]);
    expect(closed).toBe(1);
  });

  test("renames a folder, starting from its name", async () => {
    const screen = await open({ folder: SALES });
    expect(screen.byTag("h2")[0]?.text).toBe(tr.folders.form.renameTitle);
    expect(screen.byAttribute("name", "name")[0]?.value).toBe("Sales");

    await saveName(screen, "Sales 2026");

    expect(sent).toEqual([{ folderId: "f-sales", data: { name: "Sales 2026" } }]);
  });

  test("a name with a slash is refused before the server is asked", async () => {
    const screen = await open({});

    await saveName(screen, "a/b");

    expect(sent).toEqual([]);
    expect(screen.text()).toContain(tr.folders.form.errors.nameSlash);
  });

  test("a name a sibling already has shows on the name field and keeps the dialog open", async () => {
    answer = (handlers) =>
      handlers.onError(new ApiError("taken", { status: 409, code: "DOC_STA_003" }));
    const screen = await open({});

    await saveName(screen, "Sales");

    expect(screen.text()).toContain(tr.errors.folderNameTaken);
    expect(closed).toBe(0);
  });
});
