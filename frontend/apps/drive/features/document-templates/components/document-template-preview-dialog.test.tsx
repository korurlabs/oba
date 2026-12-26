import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { createContext, useContext, type ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { DocumentTemplateDetail } from "@oba/shared/features/document-templates/schemas";

// The dialog shell is fixed: a Radix portal needs a browser, so its parts render in
// place, the content shows only while the dialog is open, and a close button stands
// in for the dismiss. The template queries, the list filters, the legal entities, the
// role and the links are stand-ins. The list view, the form dialog, the preview dialog
// and the messages are real.
const DialogState = createContext<{ open: boolean; set: (open: boolean) => void }>({
  open: false,
  set: () => undefined,
});

const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualTemplates = {
  ...(await import("@oba/shared/features/document-templates/hooks/use-document-templates")),
};
const actualFilterParams = { ...(await import("../hooks/use-document-template-filter-params")) };
const actualLegalEntities = {
  ...(await import("@oba/shared/features/documents/hooks/use-legal-entities")),
};
const actualAdmin = { ...(await import("@/hooks/use-is-organization-admin")) };
const actualRelations = { ...(await import("@/features/relations/hooks/use-can-read-relations")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualFileField = { ...(await import("./document-template-file-field")) };

mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: ({
    open,
    onOpenChange,
    children,
  }: {
    open: boolean;
    onOpenChange: (open: boolean) => void;
    children: ReactNode;
  }) => <DialogState.Provider value={{ open, set: onOpenChange }}>{children}</DialogState.Provider>,
  DialogContent: ({ children }: { children: ReactNode }) => {
    const { open, set } = useContext(DialogState);
    return open ? (
      <div role="dialog">
        {children}
        <button type="button" onClick={() => set(false)}>
          Close
        </button>
      </div>
    ) : null;
  },
  DialogHeader: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DialogFooter: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children: ReactNode }) => <p>{children}</p>,
}));

let stored: DocumentTemplateDetail;
let loadFails: boolean;
let folder: string | null;
let page: number;
const filterUpdates: unknown[][] = [];
const recordFilters = (...update: unknown[]) => {
  filterUpdates.push(update);
  return Promise.resolve();
};
let canPickRelation: boolean;
const refetched: string[] = [];
const idle = { isPending: false, mutate: () => undefined };

mock.module("@oba/shared/features/document-templates/hooks/use-document-templates", () => ({
  ...actualTemplates,
  useDocumentTemplates: () => ({
    data: {
      data: page === 1 ? [stored] : [],
      pagination: { currentPage: 1, totalPages: 1, totalElements: 1 },
    },
    isError: false,
    isFetching: false,
    isPlaceholderData: false,
  }),
  useDocumentTemplate: (templateId: string, { enabled = true }: { enabled?: boolean } = {}) => {
    const refetch = () => {
      refetched.push(templateId);
      return Promise.resolve();
    };
    if (!enabled || templateId !== stored.id) {
      return { data: undefined, isError: false, error: null, refetch };
    }
    return loadFails
      ? { data: undefined, isError: true, error: new Error("Network Error"), refetch }
      : { data: { data: stored }, isError: false, error: null, refetch };
  },
  useCreateDocumentTemplate: () => idle,
  useUpdateDocumentTemplate: () => idle,
  useReplaceDocumentTemplateFiles: () => idle,
  useDeleteDocumentTemplate: () => idle,
}));
mock.module("../hooks/use-document-template-filter-params", () => ({
  ...actualFilterParams,
  useDocumentTemplateFilterParams: () => [
    {
      search: null,
      type: null,
      language: null,
      legalEntity: null,
      page,
      folder,
      relation: null,
    },
    recordFilters,
  ],
}));
mock.module("@oba/shared/features/documents/hooks/use-legal-entities", () => ({
  ...actualLegalEntities,
  useLegalEntities: () => ({
    data: { data: [] },
    isPending: false,
    isLoading: false,
    isError: false,
    error: null,
    fetchStatus: "idle",
  }),
}));
mock.module("@/hooks/use-is-organization-admin", () => ({
  ...actualAdmin,
  useIsOrganizationAdmin: () => false,
}));
mock.module("@/features/relations/hooks/use-can-read-relations", () => ({
  ...actualRelations,
  useCanReadRelations: () => canPickRelation,
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ href, children, ...props }: { href: string; children: ReactNode }) => (
    <a href={href} {...props}>
      {children}
    </a>
  ),
}));
mock.module("./document-template-file-field", () => ({
  ...actualFileField,
  DocumentTemplateFileField: () => null,
}));

afterAll(() => {
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module(
    "@oba/shared/features/document-templates/hooks/use-document-templates",
    () => actualTemplates
  );
  mock.module("../hooks/use-document-template-filter-params", () => actualFilterParams);
  mock.module("@oba/shared/features/documents/hooks/use-legal-entities", () => actualLegalEntities);
  mock.module("@/hooks/use-is-organization-admin", () => actualAdmin);
  mock.module("@/features/relations/hooks/use-can-read-relations", () => actualRelations);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("./document-template-file-field", () => actualFileField);
});

const { DocumentTemplatesView } = await import("./document-templates-view");
const { DocumentTemplateFormDialog } = await import("./document-template-form-dialog");

const SIGNED_URL = "https://storage.example.net/oba/0b1c.pdf?sv=2025&sig=abc";
const tr = en.documentTemplates;

beforeEach(() => {
  stored = {
    id: "tpl-1",
    name: "Offer NL",
    type: "PROPOSAL",
    language: "NL",
    legalEntityId: null,
    legalEntityShortName: null,
    ready: true,
    updatedAt: "2026-11-30T09:00:00Z",
    createdAt: "2026-11-20T09:00:00Z",
    htmlUrl: "https://storage.example.net/oba/0b1c.html?sv=2025&sig=abc",
    pdfUrl: SIGNED_URL,
  };
  loadFails = false;
  folder = null;
  page = 1;
  filterUpdates.length = 0;
  canPickRelation = false;
  refetched.length = 0;
});

afterEach(async () => {
  await cleanup();
});

function withMessages(children: ReactNode) {
  return (
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {children}
    </NextIntlClientProvider>
  );
}

async function openFromGallery(): Promise<Screen> {
  const screen = await renderLive(withMessages(<DocumentTemplatesView />));
  await screen.byAttribute("aria-pressed", "false").at(-1)?.click();
  await screen.byText(tr.previewAction)?.click();
  await screen.settle();
  return screen;
}

function frameSource(screen: Screen): string | null {
  // What follows "#" only tells the viewer how to show the file.
  return screen.byTag("iframe")[0]?.attribute("src")?.split("#")[0] ?? null;
}

describe("document template preview", () => {
  // Storage serves the signed link as an inline PDF, so the frame and the links use it as is.
  test("Preview in the details of a selected card opens the signed PDF inline", async () => {
    const screen = await openFromGallery();

    expect(screen.byTag("h2").map((title) => title.text)).toContain(stored.name);
    expect(frameSource(screen)).toBe(SIGNED_URL);
    expect(screen.byText(tr.openPdf)?.attribute("href")).toBe(SIGNED_URL);
    expect(screen.byText(tr.openPdf)?.attribute("target")).toBe("_blank");
    expect(screen.byText(tr.downloadPdf)?.attribute("href")).toBe(SIGNED_URL);
    expect(screen.byText(tr.downloadPdf)?.attribute("download")).toBe("Offer NL.pdf");
  });

  test("the edit dialog's link opens the same preview instead of a new tab", async () => {
    const screen = await renderLive(
      withMessages(
        <DocumentTemplateFormDialog templateId={stored.id} open onOpenChange={() => undefined} />
      )
    );
    const link = screen.byText(tr.form.openCurrentPdf);
    expect(link?.attribute("href")).toBeNull();
    expect(screen.byTag("iframe")).toHaveLength(0);

    await link?.click();
    await screen.settle();

    expect(screen.byTag("h2").map((title) => title.text)).toContain(stored.name);
    expect(frameSource(screen)).toBe(SIGNED_URL);
  });

  test("closing the preview removes the frame", async () => {
    const screen = await openFromGallery();
    expect(frameSource(screen)).toBe(SIGNED_URL);

    await screen.byText("Close")?.click();

    expect(screen.byTag("iframe")).toHaveLength(0);
  });

  test("a template that fails to load shows an error whose retry signs a fresh link", async () => {
    loadFails = true;
    const screen = await openFromGallery();

    expect(screen.text()).toContain(tr.loadOneError);
    expect(screen.byTag("iframe")).toHaveLength(0);

    loadFails = false;
    await screen.byText(en.errors.tryAgain)?.click();
    await screen.settle();

    expect(refetched).toEqual([stored.id]);
  });

  test("a template without files says so and shows no frame", async () => {
    stored = { ...stored, ready: false, htmlUrl: null, pdfUrl: null };
    const screen = await openFromGallery();

    expect(screen.text()).toContain(tr.previewNoFiles);
    expect(screen.byTag("iframe")).toHaveLength(0);
  });
});

describe("document templates gallery", () => {
  const useLinks = (screen: Screen) =>
    screen.byAttribute("aria-label", `Use ${stored.name}`).map((link) => link.attribute("href"));

  test("a document from a template goes into the folder the user came from", async () => {
    folder = "f-sales";
    canPickRelation = true;
    const screen = await renderLive(withMessages(<DocumentTemplatesView />));
    const href = "/documents/new?template=tpl-1&folder=f-sales";
    expect(useLinks(screen)).toEqual([href]);

    await screen.byAttribute("aria-pressed", "false").at(-1)?.click();
    expect(screen.byText(tr.useTemplate)?.attribute("href")).toBe(href);
    // The user is no admin.
    expect(screen.byText(tr.new)).toBeNull();
    expect(screen.byText(tr.editAction)).toBeNull();
  });

  test("a member who can not pick a relation, and a signature, get no Use", async () => {
    expect(useLinks(await renderLive(withMessages(<DocumentTemplatesView />)))).toEqual([]);
    await cleanup();

    canPickRelation = true;
    stored = { ...stored, type: "SIGNATURE" };
    expect(useLinks(await renderLive(withMessages(<DocumentTemplatesView />)))).toEqual([]);
  });
});

test("a page past the last one opens the last page and never says there are no templates", async () => {
  page = 9;
  const screen = await renderLive(withMessages(<DocumentTemplatesView />));

  expect(filterUpdates).toEqual([[{ page: 1 }, { history: "replace" }]]);
  expect(screen.text()).not.toContain(tr.empty);
  expect(screen.text()).not.toContain(tr.emptyFiltered);
});
