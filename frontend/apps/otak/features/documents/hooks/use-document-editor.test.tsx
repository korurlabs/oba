import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

// The editor call and the organization are stand-ins; the hook registers its
// query in a real client, so the test reads the key and options it set.
let requested: [string, string][];

const actualApi = { ...(await import("../api")) };
const actualOrganization = { ...(await import("@/hooks/use-organization-id")) };

mock.module("../api", () => ({
  ...actualApi,
  getDocumentEditor: (documentId: string, mode: string) => {
    requested.push([documentId, mode]);
    return Promise.resolve({ success: true, data: null });
  },
}));
mock.module("@/hooks/use-organization-id", () => ({
  ...actualOrganization,
  useOrganizationId: () => "org-1",
}));

afterAll(() => {
  mock.module("../api", () => actualApi);
  mock.module("@/hooks/use-organization-id", () => actualOrganization);
});

const { useDocumentEditor } = await import("./use-document-editor");

/** The query the hook registers on its first render. */
function editorQuery(documentId: string, mode?: "EDIT" | "VIEW") {
  const client = new QueryClient();
  function Probe() {
    useDocumentEditor(documentId, mode);
    return null;
  }
  renderToStaticMarkup(
    <QueryClientProvider client={client}>
      <Probe />
    </QueryClientProvider>
  );
  const query = client.getQueryCache().getAll()[0];
  if (query === undefined) throw new Error("The hook registered no query");
  return query;
}

beforeEach(() => {
  requested = [];
});

describe("useDocumentEditor", () => {
  test("keys the config by organization, document and mode, EDIT by default", () => {
    expect(editorQuery("d-1").queryKey).toEqual(["documents", "org-1", "editor", "d-1", "EDIT"]);
    expect(editorQuery("d-1", "VIEW").queryKey).toEqual([
      "documents",
      "org-1",
      "editor",
      "d-1",
      "VIEW",
    ]);
  });

  test("never reuses or keeps a short-lived config, and does not refetch on focus", () => {
    const { options } = editorQuery("d-1");
    expect(options).toMatchObject({
      staleTime: 0,
      gcTime: 0,
      refetchOnWindowFocus: false,
      refetchOnReconnect: false,
    });
  });

  test("asks for the document in the mode given", async () => {
    await editorQuery("d-1", "VIEW").fetch();
    expect(requested).toEqual([["d-1", "VIEW"]]);
  });

  test("waits for a document id", () => {
    expect(editorQuery("").options).toMatchObject({ enabled: false });
  });
});
