import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { useEffect, type ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { DocumentEditor as DocumentEditorData } from "@oba/shared/features/documents/schemas";

// The editor page with the real messages. The queries, the link and the
// editor server's script are stand-ins: the script either loads, defining
// DocsAPI, or fails.
type EditorQuery = { data?: { data: DocumentEditorData }; isError: boolean; error: unknown };
let editorQuery: EditorQuery;
let scriptLoads: boolean;
let defineDocsApi: boolean;
let loadedScripts: string[];
let started: { containerId: string; config: Record<string, unknown> }[];
let destroyed: number;
let reportError: ((event: unknown) => void) | undefined;

const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualDocuments = { ...(await import("@oba/shared/features/documents/hooks/use-documents")) };
const actualEditorHook = { ...(await import("../hooks/use-document-editor")) };
const actualOrganization = {
  ...(await import("@oba/shared/features/organizations/hooks/use-organization-id")),
};
const actualScript = { ...(await import("next/script")) };

class FakeDocEditor {
  constructor(containerId: string, config: Record<string, unknown>) {
    started.push({ containerId, config });
    reportError = (config.events as { onError: (event: unknown) => void }).onError;
  }
  destroyEditor() {
    destroyed += 1;
  }
}

function FakeScript({
  src,
  onReady,
  onError,
}: {
  src: string;
  onReady: () => void;
  onError: (error: unknown) => void;
}) {
  useEffect(() => {
    loadedScripts.push(src);
    if (!scriptLoads) {
      onError(new Error("script failed"));
      return;
    }
    if (defineDocsApi) {
      (window as unknown as { DocsAPI: unknown }).DocsAPI = { DocEditor: FakeDocEditor };
    }
    onReady();
    // eslint-disable-next-line react-hooks/exhaustive-deps -- the stand-in loads once, as next/script does
  }, []);
  return null;
}

mock.module("next/script", () => ({ ...actualScript, default: FakeScript }));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ children, ...props }: { href: string; children: ReactNode }) => (
    <a {...props}>{children}</a>
  ),
}));
mock.module("@oba/shared/features/documents/hooks/use-documents", () => ({
  ...actualDocuments,
  useDocument: () => ({ data: { data: { title: "Offerte Fabrikam" } } }),
}));
mock.module("../hooks/use-document-editor", () => ({
  ...actualEditorHook,
  useDocumentEditor: () => editorQuery,
}));
mock.module("@oba/shared/features/organizations/hooks/use-organization-id", () => ({
  ...actualOrganization,
  useOrganizationId: () => "org-1",
}));

afterAll(() => {
  mock.module("next/script", () => actualScript);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@oba/shared/features/documents/hooks/use-documents", () => actualDocuments);
  mock.module("../hooks/use-document-editor", () => actualEditorHook);
  mock.module(
    "@oba/shared/features/organizations/hooks/use-organization-id",
    () => actualOrganization
  );
});

const { DocumentEditor } = await import("./document-editor");

const tr = en.documents.editor;
const CONFIG = { document: { key: "blob-1" }, token: "signed" };

beforeEach(() => {
  editorQuery = {
    data: { data: { documentServerUrl: "https://otak.example/office", config: CONFIG } },
    isError: false,
    error: null,
  };
  scriptLoads = true;
  defineDocsApi = true;
  loadedScripts = [];
  started = [];
  destroyed = 0;
  reportError = undefined;
});

afterEach(async () => {
  await cleanup();
});

function render(queryClient = new QueryClient()): Promise<Screen> {
  return renderLive(
    <QueryClientProvider client={queryClient}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <DocumentEditor documentId="d-1" />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
}

function apiError(status: number, code: string): ApiError {
  return new ApiError("refused", { status, code });
}

describe("DocumentEditor", () => {
  test("loads the editor script once and starts the editor with the signed config", async () => {
    const screen = await render();

    expect(loadedScripts).toEqual([
      "https://otak.example/office/web-apps/apps/api/documents/api.js",
    ]);
    expect(started).toHaveLength(1);
    expect(started[0]?.config).toMatchObject(CONFIG);
    expect(screen.byAttribute("id", started[0]?.containerId ?? "")).toHaveLength(1);
    expect(screen.text()).toContain("Offerte Fabrikam");
    expect(screen.byAttribute("aria-label", tr.back)[0]?.attribute("href")).toBe("/documents/d-1");
    expect(screen.text()).not.toContain(tr.errorTitle);
  });

  test("shows the loading state while the config is fetched", async () => {
    editorQuery = { isError: false, error: null };
    const screen = await render();

    expect(screen.byAttribute("aria-label", tr.loading)).toHaveLength(1);
    expect(loadedScripts).toEqual([]);
  });

  test("destroys the editor and refreshes the document when the page is left", async () => {
    const queryClient = new QueryClient();
    const invalidated: unknown[] = [];
    queryClient.invalidateQueries = ((filters: { queryKey: unknown }) => {
      invalidated.push(filters.queryKey);
      return Promise.resolve();
    }) as QueryClient["invalidateQueries"];
    const screen = await render(queryClient);

    await screen.unmount();

    expect(destroyed).toBe(1);
    expect(invalidated).toContainEqual(["documents", "org-1", "detail", "d-1"]);
    expect(invalidated).toContainEqual(["documents", "org-1", "list"]);
  });

  test("a script that fails to load shows the error with Reload page", async () => {
    scriptLoads = false;
    const screen = await render();

    expect(screen.text()).toContain(tr.errorTitle);
    expect(screen.text()).toContain(tr.loadFailed);
    expect(started).toHaveLength(0);

    const reload = mock(() => undefined);
    (window as unknown as { location: { reload: () => void } }).location = { reload };
    await screen.byText(tr.reload)?.click();
    expect(reload).toHaveBeenCalledTimes(1);
  });

  test("a script without DocsAPI shows the error", async () => {
    defineDocsApi = false;
    const screen = await render();

    expect(screen.text()).toContain(tr.loadFailed);
    expect(screen.byText(tr.reload)).not.toBeNull();
  });

  test("an error the editor reports replaces it with the error", async () => {
    const screen = await render();

    await screen.act(() => reportError?.({ data: { errorCode: -1 } }));

    expect(screen.text()).toContain(tr.loadFailed);
    expect(destroyed).toBe(1);
  });

  test.each([
    [422, "DOC_VAL_008", tr.notEditable],
    [409, "DOC_STA_005", tr.notConfigured],
    [404, "DOC_NOT_002", en.documents.errors.notFound],
    [403, "APP_SEC_001", en.documents.errors.noDriveAccess],
  ])("a %i %s from the config request shows its text", async (status, code, text) => {
    editorQuery = { isError: true, error: apiError(status, code) };
    const screen = await render();

    expect(screen.text()).toContain(tr.errorTitle);
    expect(screen.text()).toContain(text);
    expect(screen.byText(tr.reload)).not.toBeNull();
    expect(loadedScripts).toEqual([]);
  });
});
