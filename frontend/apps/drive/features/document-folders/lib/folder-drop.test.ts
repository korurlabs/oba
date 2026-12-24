import { describe, expect, test } from "bun:test";
import type { FolderPickerTarget } from "../components/folder-picker-dialog";
import type { DocumentFolder } from "../schemas";
import type { DocumentListItem } from "@oba/shared/features/documents/schemas";
import { canMoveInto, resolveLibraryDrop } from "./folder-drop";

// Korur
//   Sales
//     Offers
//   Legal
// Archive
function folder(id: string, parentId: string | null): DocumentFolder {
  return {
    id,
    parentId,
    name: id,
    documentCount: 0,
    updatedBy: { id: "user-1", displayName: "Merthan Tukus" },
    updatedAt: "2026-12-01T09:00:00Z",
  };
}
const FOLDERS = [
  folder("korur", null),
  folder("sales", "korur"),
  folder("offers", "sales"),
  folder("legal", "korur"),
  folder("archive", null),
];
const byId = (id: string) => FOLDERS.find((item) => item.id === id) as DocumentFolder;
const dragFolder = (id: string): FolderPickerTarget => ({ kind: "folder", folder: byId(id) });
const dragDocument = (folderId: string | null): FolderPickerTarget => ({
  kind: "document",
  document: { id: "d-1", folderId } as DocumentListItem,
});

describe("canMoveInto", () => {
  test("a folder moves into a folder outside its subtree", () => {
    expect(canMoveInto(FOLDERS, dragFolder("archive"), "korur")).toBe(true);
    expect(canMoveInto(FOLDERS, dragFolder("offers"), "legal")).toBe(true);
  });

  test("a folder never moves into itself or its own subtree", () => {
    expect(canMoveInto(FOLDERS, dragFolder("sales"), "sales")).toBe(false);
    expect(canMoveInto(FOLDERS, dragFolder("sales"), "offers")).toBe(false);
    expect(canMoveInto(FOLDERS, dragFolder("korur"), "offers")).toBe(false);
  });

  test("a drop on the place an item already sits is no target", () => {
    expect(canMoveInto(FOLDERS, dragFolder("sales"), "korur")).toBe(false);
    expect(canMoveInto(FOLDERS, dragFolder("archive"), null)).toBe(false);
    expect(canMoveInto(FOLDERS, dragDocument("sales"), "sales")).toBe(false);
  });

  test("a document moves into any other folder or the root", () => {
    expect(canMoveInto(FOLDERS, dragDocument("sales"), "offers")).toBe(true);
    expect(canMoveInto(FOLDERS, dragDocument("sales"), null)).toBe(true);
  });
});

describe("resolveLibraryDrop", () => {
  test("a folder dropped on a folder row moves under that folder", () => {
    expect(resolveLibraryDrop(FOLDERS, dragFolder("archive"), { folderId: "sales" })).toEqual({
      kind: "folder",
      folderId: "archive",
      parentId: "sales",
    });
  });

  test("a folder dropped on a breadcrumb step moves to that ancestor or the root", () => {
    // Inside Korur > Sales, Offers is dragged onto the steps of the way back.
    expect(resolveLibraryDrop(FOLDERS, dragFolder("offers"), { folderId: "korur" })).toEqual({
      kind: "folder",
      folderId: "offers",
      parentId: "korur",
    });
    expect(resolveLibraryDrop(FOLDERS, dragFolder("offers"), { folderId: null })).toEqual({
      kind: "folder",
      folderId: "offers",
      parentId: null,
    });
  });

  test("a document dropped on a breadcrumb step is filed there", () => {
    expect(resolveLibraryDrop(FOLDERS, dragDocument("offers"), { folderId: null })).toEqual({
      kind: "document",
      documentId: "d-1",
      folderId: null,
    });
  });

  test("a drop into the own subtree, or over no target, moves nothing", () => {
    expect(resolveLibraryDrop(FOLDERS, dragFolder("korur"), { folderId: "sales" })).toBeNull();
    expect(resolveLibraryDrop(FOLDERS, dragFolder("archive"), undefined)).toBeNull();
    expect(resolveLibraryDrop(FOLDERS, undefined, { folderId: "sales" })).toBeNull();
  });
});
