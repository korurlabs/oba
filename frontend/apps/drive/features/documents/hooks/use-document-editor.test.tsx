import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

// The editor call and the organization are stand-ins; the hook registers its
// query in a real client, so the test reads the key and options it set.
let requested: [string, string][];

const actualApi = { ...(await import("@oba/shared/features/documents/api")) };
const actualOrganization = {
  ...(await import("@oba/shared/features/organizations/hooks/use-organization-id")),
};

mock.module("@oba/shared/features/documents/api", () => ({
  ...actualApi,
  getDocumentEditor: (documentId: string, mode: string) => {
    requested.push([documentId, mode]);
    return Promise.resolve({ success: true, data: null });
  },
}));
mock.module("@oba/shared/features/organizations/hooks/use-organization-id", () => ({
  ...actualOrganization,
  useOrganizationId: () => "org-1",
}));

afterAll(() => {
  mock.module("@oba/shared/features/documents/api", () => actualApi);
  mock.module(
    "@oba/shared/features/organizations/hooks/use-organization-id",
    () => actualOrganization
  );
});

const { useDocumentEditor } = await import("./use-document-editor");
const { DOCUMENT_KEYS } = await import("@oba/shared/features/documents/hooks/query-keys");

/** The query the hook registers on its first render. */
function editorQuery(
  documentId: string,
  mode?: "EDIT" | "VIEW",
  client: QueryClient = new QueryClient()
) {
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
    expect(editorQuery("d-1").queryKey).toEqual(["document-editor", "org-1", "d-1", "EDIT"]);
    expect(editorQuery("d-1", "VIEW").queryKey).toEqual([
      "document-editor",
      "org-1",
      "d-1",
      "VIEW",
    ]);
  });

  test("is not refetched when every document query is invalidated", async () => {
    const client = new QueryClient();
    const query = editorQuery("d-1", "EDIT", client);
    await client.invalidateQueries({ queryKey: DOCUMENT_KEYS.all("org-1") });
    expect(query.state.isInvalidated).toBe(false);
    expect(requested).toEqual([]);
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
