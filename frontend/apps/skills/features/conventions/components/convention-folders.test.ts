import { describe, expect, test } from "bun:test";

import type { ScopeFile } from "@/features/scope/components/scope-files";

import { conventionGroups } from "./convention-files";
import {
  folderKey,
  folderWithParents,
  folderRows,
  openingFolder,
  parseOpenFolders,
  sameOpenFolders,
  serializeOpenFolders,
  toggledFolder,
  visibleRows,
  type VisibleRow,
} from "./convention-folders";

const PERSISTENCE = ".agents/skills/backend-persistence/references";
const UI = ".agents/skills/frontend-ui/references";
const OLD = "docs/private/conventions";

function doc(path: string): ScopeFile {
  return {
    path,
    mode: "FILE",
    sha256: null,
    size: null,
    target: null,
    alwaysOn: null,
    versionId: "v-1",
    ownerId: "p-1",
  };
}

const DOCS = [
  doc(`${OLD}/_index.md`),
  doc(`${OLD}/backend/01-entities.md`),
  doc(`${UI}/01-components.md`),
  doc(`${UI}/08-shadcn/cli.md`),
  doc(`${UI}/08-shadcn/deep/x.md`),
  doc(`${PERSISTENCE}/62-flyway.md`),
  doc(`${OLD}/security/deep/01-secrets.md`),
];
const ROWS = folderRows(conventionGroups(DOCS));

/** Each row by its key below `.agents/skills/` or the old location, or a doc's file name. */
function short(key: string): string {
  return key.replace(".agents/skills/", "").replace(`${OLD}`, "old");
}

function names(rows: readonly VisibleRow[]): string[] {
  return rows.map((entry: VisibleRow) =>
    entry.kind === "folder"
      ? `${short(entry.row.key)}${entry.open ? " open" : ""}`
      : `  ${entry.file.path.slice(entry.row.folder.length)}`
  );
}

describe("open folders in the URL", () => {
  test("a folder is keyed by its repository path without the trailing slash", () => {
    expect(folderKey(`${PERSISTENCE}/`)).toBe(PERSISTENCE);
    expect(folderKey(`${UI}/08-shadcn/`)).toBe(`${UI}/08-shadcn`);
    expect(folderKey(`${OLD}/backend/`)).toBe(`${OLD}/backend`);
  });

  test("parsing drops blanks, slashes at the ends and repeats, and sorts", () => {
    expect(parseOpenFolders(null)).toEqual([]);
    expect(parseOpenFolders("")).toEqual([]);
    expect(parseOpenFolders("security, backend/,,backend")).toEqual(["backend", "security"]);
  });

  test("serialising sorts, so equal sets give equal values", () => {
    expect(serializeOpenFolders(["security", "backend", "security"])).toBe("backend,security");
    expect(serializeOpenFolders([])).toBe("");
    expect(sameOpenFolders(["a", "b"], ["b", "a"])).toBe(true);
    expect(sameOpenFolders(["a"], ["a", "b"])).toBe(false);
  });

  test("toggling opens a closed folder and closes an open one", () => {
    expect(toggledFolder(["security"], "backend")).toEqual(["backend", "security"]);
    expect(toggledFolder(["backend", "security"], "backend")).toEqual(["security"]);
  });

  test("a folder's parents stop at its area, never above it", () => {
    expect(folderWithParents(`${UI}/08-shadcn/deep`)).toEqual([
      UI,
      `${UI}/08-shadcn`,
      `${UI}/08-shadcn/deep`,
    ]);
    expect(folderWithParents(PERSISTENCE)).toEqual([PERSISTENCE]);
    expect(folderWithParents(`${OLD}/backend`)).toEqual([OLD, `${OLD}/backend`]);
    for (const key of [...folderWithParents(`${UI}/08-shadcn`), ...folderWithParents(OLD)]) {
      expect([".agents", ".agents/skills", "docs", "docs/private"]).not.toContain(key);
    }
  });

  test("a key outside every area, such as an old one, opens nothing", () => {
    expect(folderWithParents("backend")).toEqual([]);
    expect(folderWithParents(".")).toEqual([]);
  });

  test("opening a nested folder opens the folders above it too", () => {
    expect(openingFolder(["x"], `${UI}/08-shadcn/`)).toEqual([UI, `${UI}/08-shadcn`, "x"]);
    expect(openingFolder([], `${OLD}/`)).toEqual([OLD]);
  });
});

describe("folderRows", () => {
  /** Folder rows list skills by name, then the old location, each area in tree order. */
  test("skills by name, then the old location, each area's folders in tree order", () => {
    expect(ROWS.map((row) => short(row.key))).toEqual([
      "backend-persistence/references",
      "frontend-ui/references",
      "frontend-ui/references/08-shadcn",
      "frontend-ui/references/08-shadcn/deep",
      "old",
      "old/backend",
      "old/security",
      "old/security/deep",
    ]);
    expect(ROWS.map((row) => row.label)).toEqual([
      "backend-persistence",
      "frontend-ui",
      "08-shadcn/",
      "deep/",
      null,
      "backend/",
      "security/",
      "deep/",
    ]);
    expect(ROWS.map((row) => row.depth)).toEqual([0, 0, 1, 2, 0, 1, 1, 2]);
    expect(ROWS.map((row) => row.parentKey)).toEqual([
      null,
      null,
      UI,
      `${UI}/08-shadcn`,
      null,
      OLD,
      OLD,
      `${OLD}/security`,
    ]);
    expect(ROWS.map((row) => row.old)).toEqual([
      false,
      false,
      false,
      false,
      true,
      true,
      true,
      true,
    ]);
  });

  test("an area counts every doc below it; a folder its own and nested", () => {
    expect(ROWS.map((row) => row.count)).toEqual([1, 3, 2, 1, 3, 1, 1, 1]);
    expect(ROWS.find((row) => row.key === `${OLD}/security`)?.docs).toEqual([]);
  });
});

describe("visibleRows", () => {
  test("with every folder closed only the areas show", () => {
    expect(names(visibleRows(ROWS, []))).toEqual([
      "backend-persistence/references",
      "frontend-ui/references",
      "old",
    ]);
  });

  test("an open area shows its own docs, then its folders", () => {
    expect(names(visibleRows(ROWS, [UI, OLD]))).toEqual([
      "backend-persistence/references",
      "frontend-ui/references open",
      "  01-components.md",
      "frontend-ui/references/08-shadcn",
      "old open",
      "  _index.md",
      "old/backend",
      "old/security",
    ]);
  });

  test("a nested folder stays hidden while the folder above it is closed", () => {
    expect(names(visibleRows(ROWS, [`${UI}/08-shadcn`]))).toEqual([
      "backend-persistence/references",
      "frontend-ui/references",
      "old",
    ]);
    expect(names(visibleRows(ROWS, [UI, `${UI}/08-shadcn`]))).toEqual([
      "backend-persistence/references",
      "frontend-ui/references open",
      "  01-components.md",
      "frontend-ui/references/08-shadcn open",
      "  cli.md",
      "frontend-ui/references/08-shadcn/deep",
      "old",
    ]);
  });
});
