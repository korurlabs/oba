import { describe, expect, test } from "bun:test";
import type { DocumentFolder } from "@/features/document-folders/schemas";
import type { DocumentListItem } from "@oba/shared/features/documents/schemas";
import type { DocumentFilterParams } from "./document-filters";
import { buildDocumentLibraryRows, documentLibraryRowId } from "./document-library-rows";

const NO_FILTERS: DocumentFilterParams = {
  view: null,
  folder: null,
  search: null,
  relation: null,
  legalEntity: null,
  language: null,
  type: null,
  page: 1,
};

function folder(id: string, name: string, parentId: string | null = null): DocumentFolder {
  return {
    id,
    parentId,
    name,
    documentCount: 0,
    updatedBy: { id: "user-1", displayName: "Merthan Tukus" },
    updatedAt: "2026-12-01T09:00:00Z",
  };
}

function document(id: string, title: string): DocumentListItem {
  return {
    id,
    title,
    type: "CONTRACT",
    language: "EN",
    entityType: "RELATION",
    entityId: "rel-1",
    relationId: "rel-1",
    relationName: "Acme",
    legalEntityId: "le-1",
    legalEntityShortName: "Korur",
    templateId: null,
    folderId: null,
    ready: true,
    snapshotCount: 0,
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
}

const FOLDERS = [
  folder("f-sales", "sales"),
  folder("f-offers", "Offers", "f-sales"),
  folder("f-contracts", "Contracts"),
  folder("f-archive", "archive", "f-sales"),
];
// The server's order, newest first; the rows keep it.
const DOCUMENTS = [document("d-2", "Zeta offer"), document("d-1", "Alpha offer")];

function ids(filters: DocumentFilterParams): string[] {
  return buildDocumentLibraryRows(FOLDERS, DOCUMENTS, filters).map(documentLibraryRowId);
}

describe("buildDocumentLibraryRows", () => {
  test("lists the root folders by name first, then the documents in server order", () => {
    expect(ids(NO_FILTERS)).toEqual([
      "folder:f-contracts",
      "folder:f-sales",
      "document:d-2",
      "document:d-1",
    ]);
  });

  test("an open folder lists its own subfolders only", () => {
    expect(ids({ ...NO_FILTERS, folder: "f-sales" })).toEqual([
      "folder:f-archive",
      "folder:f-offers",
      "document:d-2",
      "document:d-1",
    ]);
  });

  test("an empty folder without documents has no rows", () => {
    expect(buildDocumentLibraryRows(FOLDERS, [], { ...NO_FILTERS, folder: "f-offers" })).toEqual(
      []
    );
  });

  test("pages after the first hold documents only", () => {
    expect(ids({ ...NO_FILTERS, page: 2 })).toEqual(["document:d-2", "document:d-1"]);
  });

  test("the recent view holds documents only", () => {
    expect(ids({ ...NO_FILTERS, view: "recent" })).toEqual(["document:d-2", "document:d-1"]);
  });

  test("a page below one counts as the first", () => {
    expect(ids({ ...NO_FILTERS, page: 0 })).toContain("folder:f-sales");
  });

  test("the search narrows the folders by name with case ignored", () => {
    expect(ids({ ...NO_FILTERS, folder: "f-sales", search: " OFF " })).toEqual([
      "folder:f-offers",
      "document:d-2",
      "document:d-1",
    ]);
  });

  test("a folder row carries how many folders sit directly in it", () => {
    const rows = buildDocumentLibraryRows(FOLDERS, [], NO_FILTERS);
    expect(rows).toMatchObject([
      { kind: "folder", folder: { id: "f-contracts" }, subfolderCount: 0 },
      { kind: "folder", folder: { id: "f-sales" }, subfolderCount: 2 },
    ]);
  });

  test.each([
    ["relation", { relation: "rel-1" }],
    ["legal entity", { legalEntity: "le-1" }],
    ["language", { language: "EN" as const }],
    ["type", { type: "CONTRACT" as const }],
  ])("a %s filter hides the folders", (_, filter) => {
    expect(ids({ ...NO_FILTERS, ...filter })).toEqual(["document:d-2", "document:d-1"]);
  });
});

describe("documentLibraryRowId", () => {
  test("a folder and a document with one id get different row ids", () => {
    const shared = "same-id";
    expect(
      documentLibraryRowId({ kind: "folder", folder: folder(shared, "A"), subfolderCount: 0 })
    ).not.toBe(documentLibraryRowId({ kind: "document", document: document(shared, "A") }));
  });
});
