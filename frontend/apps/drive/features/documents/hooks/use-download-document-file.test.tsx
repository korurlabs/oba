import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { ApiError } from "@oba/shared/api/axios";
import en from "@/locales/en.json";

// The detail call, the organization, the toasts and the browser's location
// are stand-ins that record what the hook does; the hook and its query run
// for real.
let answer: () => Promise<unknown>;
let toasts: string[];
let opened: string[];

const actualApi = { ...(await import("@oba/shared/features/documents/api")) };
const actualOrganization = {
  ...(await import("@oba/shared/features/organizations/hooks/use-organization-id")),
};
const actualSonner = { ...(await import("sonner")) };
const actualWindow = (globalThis as { window?: unknown }).window;

mock.module("@oba/shared/features/documents/api", () => ({
  ...actualApi,
  getDocument: () => answer(),
}));
mock.module("@oba/shared/features/organizations/hooks/use-organization-id", () => ({
  ...actualOrganization,
  useOrganizationId: () => "org-1",
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    success: () => undefined,
    error: (message: string) => toasts.push(message),
  },
}));
(globalThis as { window?: unknown }).window = {
  location: { assign: (url: string) => opened.push(url) },
};

afterAll(() => {
  mock.module("@oba/shared/features/documents/api", () => actualApi);
  mock.module(
    "@oba/shared/features/organizations/hooks/use-organization-id",
    () => actualOrganization
  );
  mock.module("sonner", () => actualSonner);
  (globalThis as { window?: unknown }).window = actualWindow;
});

const { useDownloadDocumentFile } =
  await import("@oba/shared/features/documents/hooks/use-documents");

type Download = ReturnType<typeof useDownloadDocumentFile>;

/** The hook as a component sees it on its first render. */
function downloadHook(): Download {
  let hook: Download | null = null;
  function Probe() {
    hook = useDownloadDocumentFile();
    return null;
  }
  renderToStaticMarkup(
    <QueryClientProvider client={new QueryClient()}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <Probe />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
  if (hook === null) throw new Error("The hook did not render");
  return hook;
}

beforeEach(() => {
  toasts = [];
  opened = [];
});

describe("useDownloadDocumentFile", () => {
  test("opens the signed URL of the file", async () => {
    answer = () => Promise.resolve({ data: { fileUrl: "https://blob.example/a.docx?sig=1" } });

    await downloadHook()("d-1");

    expect(opened).toEqual(["https://blob.example/a.docx?sig=1"]);
    expect(toasts).toEqual([]);
  });

  test("a document without a file shows the download error", async () => {
    answer = () => Promise.resolve({ data: { fileUrl: null } });

    await downloadHook()("d-1");

    expect(opened).toEqual([]);
    expect(toasts).toEqual([en.documents.toast.downloadError]);
  });

  test("a refused fetch shows its text", async () => {
    answer = () => Promise.reject(new ApiError("gone", { status: 404, code: "DOC_NOT_002" }));

    await downloadHook()("d-1");

    expect(opened).toEqual([]);
    expect(toasts).toEqual([en.documents.errors.notFound]);
  });
});
