import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { DocumentFolder } from "@/features/document-folders/schemas";
import type { DocumentDetail } from "@oba/shared/features/documents/schemas";

// The detail page with the real breadcrumb, messages and delete hook. The
// queries, the router, the delete call, the organization, the toasts, the
// mentions panel and the edit and files dialogs are stand-ins, and the dialog
// shell renders in place because it needs a browser.
let stored: DocumentDetail;
let folders: DocumentFolder[] | undefined;
/** Whether the user holds Otak, where the relation's page lives. */
let canReadRelations = true;
// Gives the mentions stand-in a place in the page's text, to read its position.
const MENTIONS_TEXT = "[mentions]";
let deleted: string[];
let replaced: string[];
let errorToasts: string[];
// The server's message of a refusal that has no text of its own, which the dialog shows as sent.
const REFUSAL = "The document is linked to an offer";

const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualDocuments = { ...(await import("@oba/shared/features/documents/hooks/use-documents")) };
const actualFolders = {
  ...(await import("@/features/document-folders/hooks/use-document-folders")),
};
const actualTemplates = {
  ...(await import("@oba/shared/features/document-templates/hooks/use-document-templates")),
};
const actualMentions = { ...(await import("@oba/shared/features/mentions")) };
const actualEditDialog = { ...(await import("./document-edit-dialog")) };
const actualFilesDialog = { ...(await import("./document-files-dialog")) };
const actualRelationAccess = {
  ...(await import("@/features/relations/hooks/use-can-read-relations")),
};
const actualOtakLinks = { ...(await import("@/lib/otak-links")) };
const actualDocumentsApi = { ...(await import("@oba/shared/features/documents/api")) };
const actualOrganization = {
  ...(await import("@oba/shared/features/organizations/hooks/use-organization-id")),
};
const actualSonner = { ...(await import("sonner")) };
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;

mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ href, children }: { href: string; children: ReactNode }) => (
    <a href={href}>{children}</a>
  ),
  useRouter: () => ({ push: () => undefined, replace: (href: string) => replaced.push(href) }),
}));
mock.module("@oba/shared/features/documents/hooks/use-documents", () => ({
  ...actualDocuments,
  useDocument: () => ({ data: { data: stored }, isError: false, error: null }),
}));
mock.module("@oba/shared/features/documents/api", () => ({
  ...actualDocumentsApi,
  deleteDocument: (documentId: string) => {
    deleted.push(documentId);
    return Promise.reject(new Error(REFUSAL));
  },
}));
mock.module("@oba/shared/features/organizations/hooks/use-organization-id", () => ({
  ...actualOrganization,
  useOrganizationId: () => "org-1",
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    success: () => undefined,
    error: (message: string) => errorToasts.push(message),
  },
}));
mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: ({ open, children }: { open: boolean; children: ReactNode }) =>
    open ? <div>{children}</div> : null,
  DialogContent: passthrough,
  DialogHeader: passthrough,
  DialogFooter: passthrough,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: passthrough,
}));
mock.module("@/features/document-folders/hooks/use-document-folders", () => ({
  ...actualFolders,
  useDocumentFolders: () => ({ data: folders === undefined ? undefined : { data: folders } }),
}));
mock.module("@oba/shared/features/document-templates/hooks/use-document-templates", () => ({
  ...actualTemplates,
  useDocumentTemplate: () => ({ data: undefined, isError: false }),
}));
mock.module("@oba/shared/features/mentions", () => ({
  ...actualMentions,
  MentionedInPanel: ({ type, id }: { type: string; id: string }) => (
    <div data-mentioned-in={`${type}:${id}`}>{MENTIONS_TEXT}</div>
  ),
}));
mock.module("./document-edit-dialog", () => ({
  ...actualEditDialog,
  DocumentEditDialog: () => null,
}));
mock.module("./document-files-dialog", () => ({
  ...actualFilesDialog,
  DocumentFilesDialog: () => null,
}));
mock.module("@/features/relations/hooks/use-can-read-relations", () => ({
  ...actualRelationAccess,
  useCanReadRelations: () => canReadRelations,
}));
// The Otak origin comes from the run-time config, which the page reads from its root layout.
mock.module("@/lib/otak-links", () => ({
  ...actualOtakLinks,
  otakRelationUrl: (relationId: string) => `otak:/relations/${relationId}`,
}));

afterAll(() => {
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@oba/shared/features/documents/hooks/use-documents", () => actualDocuments);
  mock.module("@/features/document-folders/hooks/use-document-folders", () => actualFolders);
  mock.module(
    "@oba/shared/features/document-templates/hooks/use-document-templates",
    () => actualTemplates
  );
  mock.module("@oba/shared/features/mentions", () => actualMentions);
  mock.module("./document-edit-dialog", () => actualEditDialog);
  mock.module("./document-files-dialog", () => actualFilesDialog);
  mock.module("@/features/relations/hooks/use-can-read-relations", () => actualRelationAccess);
  mock.module("@/lib/otak-links", () => actualOtakLinks);
  mock.module("@oba/shared/features/documents/api", () => actualDocumentsApi);
  mock.module(
    "@oba/shared/features/organizations/hooks/use-organization-id",
    () => actualOrganization
  );
  mock.module("sonner", () => actualSonner);
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
});

const { DocumentDetailView } = await import("./document-detail-view");

const tr = en.documents;

function folder(id: string, name: string, parentId: string | null): DocumentFolder {
  return {
    id,
    parentId,
    name,
    documentCount: 1,
    updatedBy: { id: "user-1", displayName: "Merthan Tukus" },
    updatedAt: "2026-12-01T09:00:00Z",
  };
}

beforeEach(() => {
  stored = {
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
    folderId: "f-offers",
    ready: false,
    snapshotCount: 0,
    updatedBy: null,
    updatedAt: "2026-12-02T09:00:00Z",
    createdAt: "2026-12-01T09:00:00Z",
    htmlUrl: null,
    pdfUrl: null,
    kind: "HTML",
    fileName: null,
    contentType: null,
    fileSize: null,
    sourceModifiedAt: null,
    sourceModifiedBy: null,
    fileUrl: null,
    snapshots: [],
  };
  folders = [folder("f-sales", "Sales", null), folder("f-offers", "Offers", "f-sales")];
  canReadRelations = true;
  deleted = [];
  replaced = [];
  errorToasts = [];
});

afterEach(async () => {
  await cleanup();
});

function render(): Promise<Screen> {
  return renderLive(
    <QueryClientProvider client={new QueryClient()}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <DocumentDetailView documentId="d-1" />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
}

/** The trail's links as label and href, in order, and its last crumb. */
function trail(screen: Screen): { links: [string, string | null][]; page: string | undefined } {
  const nav = screen.byAttribute("aria-label", tr.folders.breadcrumb);
  expect(nav).toHaveLength(1);
  const links = screen
    .byTag("a")
    .filter((link) => ["Documents", "Sales", "Offers"].includes(link.text))
    .map((link): [string, string | null] => [link.text, link.attribute("href")]);
  return { links, page: screen.byAttribute("aria-current", "page")[0]?.text };
}

describe("DocumentDetailView breadcrumb", () => {
  test("leads from the library through the document's folders to the document", async () => {
    const screen = await render();

    expect(trail(screen)).toEqual({
      links: [
        ["Documents", "/documents"],
        ["Sales", "/documents?folder=f-sales"],
        ["Offers", "/documents?folder=f-offers"],
      ],
      page: "Offer 2026",
    });
  });

  test("a document at the root sits directly under the library", async () => {
    stored = { ...stored, folderId: null };
    const screen = await render();

    expect(trail(screen)).toEqual({ links: [["Documents", "/documents"]], page: "Offer 2026" });
  });

  test("while the folders load, the trail holds the library alone", async () => {
    folders = undefined;
    const screen = await render();

    expect(trail(screen)).toEqual({ links: [["Documents", "/documents"]], page: "Offer 2026" });
  });
});

describe("DocumentDetailView relation", () => {
  test("links to the relation's page in Otak for a member with Otak access", async () => {
    const screen = await render();

    expect(screen.byText("Acme BV")?.attribute("href")).toBe("otak:/relations/rel-1");
  });

  test("is plain text without Otak access", async () => {
    canReadRelations = false;
    const screen = await render();

    expect(screen.text()).toContain("Acme BV");
    expect(screen.byTag("a").some((link) => link.text === "Acme BV")).toBe(false);
  });
});

describe("DocumentDetailView of a stored file", () => {
  beforeEach(() => {
    stored = {
      ...stored,
      type: null,
      language: null,
      entityType: null,
      entityId: null,
      relationId: null,
      relationName: null,
      legalEntityId: null,
      legalEntityShortName: null,
      kind: "FILE",
      fileName: "Offerte Fabrikam.docx",
      contentType: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
      fileSize: 1572864,
      sourceModifiedAt: "2025-03-02T14:10:00Z",
      sourceModifiedBy: "Jan de Vries",
      fileUrl: "https://blob.example/offerte.docx?sig=1",
    };
  });

  test("shows the file card with its download in place of the preview", async () => {
    const screen = await render();

    expect(screen.text()).toContain(tr.detail.file);
    expect(screen.text()).toContain("Offerte Fabrikam.docx");
    expect(screen.text()).toContain("1.5 MB");
    expect(screen.text()).toContain("Jan de Vries");
    expect(screen.byText(tr.detail.downloadFile)?.attribute("href")).toBe(
      "https://blob.example/offerte.docx?sig=1"
    );
    expect(screen.text()).not.toContain(tr.detail.preview);
    expect(screen.text()).not.toContain(tr.detail.commandHint);
  });

  test("a Word file opens in the office editor", async () => {
    const screen = await render();

    expect(screen.byText(tr.editor.open)?.attribute("href")).toBe("/documents/d-1/edit");
  });

  test.each([
    ["a PDF", { fileName: "Offerte.pdf" }],
    ["a legacy Word file", { fileName: "Offerte.doc" }],
    ["a file over 100 MiB", { fileName: "Begroting.xlsx", fileSize: 100 * 1024 * 1024 + 1 }],
  ])("%s offers no office editor", async (_label, file) => {
    stored = { ...stored, ...file };
    const screen = await render();

    expect(screen.byText(tr.editor.open)).toBeNull();
    expect(screen.byText(tr.detail.downloadFile)).not.toBeNull();
  });

  test("an Excel file opens in the office editor", async () => {
    stored = { ...stored, fileName: "Begroting.XLSX" };
    const screen = await render();

    expect(screen.byText(tr.editor.open)).not.toBeNull();
  });

  test("offers no edit or file replacement, which the server refuses, and no owner", async () => {
    const screen = await render();

    expect(screen.byText(tr.detail.edit)).toBeNull();
    expect(screen.byText(tr.detail.replaceFiles)).toBeNull();
    expect(screen.byText(tr.detail.delete)).not.toBeNull();
    expect(screen.text()).not.toContain(tr.noRelation);
    expect(screen.text()).not.toContain(tr.detail.noFiles);
  });

  test("shows what mentions the document below its snapshots", async () => {
    const screen = await render();

    expect(screen.byAttribute("data-mentioned-in", "DOCUMENT:d-1")).toHaveLength(1);
    const snapshots = screen.text().indexOf(tr.detail.noSnapshots);
    expect(snapshots).toBeGreaterThan(-1);
    expect(screen.text().indexOf(MENTIONS_TEXT)).toBeGreaterThan(snapshots);
  });
});

describe("DocumentDetailView delete", () => {
  test("a refusal from the server leaves the dialog open with the reason shown, and no toast", async () => {
    const screen = await render();
    const button = (label: string) => screen.byTag("button").find((item) => item.text === label);

    await button(tr.detail.delete)?.click();
    await screen.settle();
    await button(tr.deleteAction)?.click();
    await screen.settle();

    expect(deleted).toEqual(["d-1"]);
    expect(replaced).toEqual([]);
    expect(screen.text()).toContain(tr.deleteTitle);
    expect(screen.text()).toContain(REFUSAL);
    expect(errorToasts).toEqual([]);
  });
});

describe("DocumentDetailView mentions", () => {
  test("shows what mentions the document below its snapshots", async () => {
    const screen = await render();

    expect(screen.byAttribute("data-mentioned-in", "DOCUMENT:d-1")).toHaveLength(1);
    const snapshots = screen.text().indexOf(tr.detail.noSnapshots);
    expect(snapshots).toBeGreaterThan(-1);
    expect(screen.text().indexOf(MENTIONS_TEXT)).toBeGreaterThan(snapshots);
  });
});
