import { describe, expect, test } from "bun:test";
import {
  ancestorsOf,
  childrenOf,
  documentFolderHref,
  folderPaths,
  subfolderCountsOf,
  subtreeIdsOf,
} from "./folder-tree";

// Contracts
//   Legal
//     NDA
//       2026
//   sales
// archive
const FOLDERS = [
  { id: "f-legal", parentId: "f-contracts", name: "Legal" },
  { id: "f-archive", parentId: null, name: "archive" },
  { id: "f-2026", parentId: "f-nda", name: "2026" },
  { id: "f-contracts", parentId: null, name: "Contracts" },
  { id: "f-nda", parentId: "f-legal", name: "NDA" },
  { id: "f-sales", parentId: "f-contracts", name: "sales" },
];

function names(folders: { name: string }[]): string[] {
  return folders.map((folder) => folder.name);
}

describe("childrenOf", () => {
  test("lists the root folders by name with case ignored", () => {
    expect(names(childrenOf(FOLDERS, null))).toEqual(["archive", "Contracts"]);
  });

  test("lists only the direct children of a folder", () => {
    expect(names(childrenOf(FOLDERS, "f-contracts"))).toEqual(["Legal", "sales"]);
  });

  test("names equal but for case keep one order by id", () => {
    const twins = [
      { id: "b", parentId: null, name: "Offers" },
      { id: "a", parentId: null, name: "offers" },
    ];
    expect(childrenOf(twins, null).map((folder) => folder.id)).toEqual(["a", "b"]);
  });
});

describe("ancestorsOf", () => {
  test("walks from the root down to the parent", () => {
    expect(names(ancestorsOf(FOLDERS, "f-2026"))).toEqual(["Contracts", "Legal", "NDA"]);
  });

  test("a root folder has no ancestors", () => {
    expect(ancestorsOf(FOLDERS, "f-archive")).toEqual([]);
  });

  test("an unknown folder has no ancestors", () => {
    expect(ancestorsOf(FOLDERS, "f-gone")).toEqual([]);
  });

  test("stops at a parent the list does not hold", () => {
    const orphan = [{ id: "f-child", parentId: "f-gone", name: "Child" }];
    expect(ancestorsOf(orphan, "f-child")).toEqual([]);
  });

  test("stops at a cycle", () => {
    const cycle = [
      { id: "a", parentId: "b", name: "A" },
      { id: "b", parentId: "a", name: "B" },
    ];
    expect(names(ancestorsOf(cycle, "a"))).toEqual(["B"]);
  });
});

describe("subtreeIdsOf", () => {
  test("holds the folder and every folder below it", () => {
    expect([...subtreeIdsOf(FOLDERS, "f-contracts")].sort()).toEqual([
      "f-2026",
      "f-contracts",
      "f-legal",
      "f-nda",
      "f-sales",
    ]);
  });

  test("a folder without children holds itself only", () => {
    expect([...subtreeIdsOf(FOLDERS, "f-archive")]).toEqual(["f-archive"]);
  });
});

describe("documentFolderHref", () => {
  test("the root opens the documents list", () => {
    expect(documentFolderHref(null)).toBe("/documents");
  });

  test("a folder opens the list narrowed to it", () => {
    expect(documentFolderHref("f-1")).toBe("/documents?folder=f-1");
  });
});

describe("subfolderCountsOf", () => {
  test("counts the direct subfolders of each folder, not the deeper ones", () => {
    const counts = subfolderCountsOf(FOLDERS);
    expect(counts.get("f-contracts")).toBe(2);
    expect(counts.get("f-legal")).toBe(1);
    expect(counts.has("f-archive")).toBe(false);
  });
});

describe("folderPaths", () => {
  test("names each folder with the folders above it, by path", () => {
    const paths = folderPaths([
      { id: "f-2", name: "Contracts", parentId: "f-1" },
      { id: "f-1", name: "Sales", parentId: null },
      { id: "f-3", name: "Legal", parentId: null },
    ]);
    expect(paths.map(({ path }) => path)).toEqual(["Legal", "Sales", "Sales / Contracts"]);
  });
});
