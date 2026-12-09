import { describe, expect, test } from "bun:test";

import type { ScopeFile } from "@/features/scope/components/scope-files";

import {
  conventionArea,
  conventionFiles,
  conventionGroups,
  conventionTitles,
  conventionVersionIds,
  fileNameTitle,
  folderOf,
  isConventionDoc,
  mountNewFileFolder,
  newFileFolder,
  type ConventionGroup,
} from "./convention-files";

function file(path: string): ScopeFile {
  return {
    path,
    mode: "FILE",
    sha256: null,
    size: null,
    target: null,
    alwaysOn: null,
    versionId: "v-1",
    ownerId: "s-1",
  };
}

/** Each group as its label (null for the old location) followed by its docs' file names. */
function outline(groups: readonly ConventionGroup[]): (string | null)[] {
  return groups.flatMap((group: ConventionGroup) => [
    group.label,
    ...group.docs.map((doc: ScopeFile) => `  ${doc.path.slice(group.folder.length)}`),
  ]);
}

const PERSISTENCE = ".agents/skills/backend-persistence/references/";
const SHADCN = ".agents/skills/frontend-ui/references/";

const FILES = [
  file(`${SHADCN}08-shadcn/cli.md`),
  file("docs/private/conventions/frontend/01-a.md"),
  file(".agents/rules/11-backend-rules.md"),
  file(`${PERSISTENCE}62-flyway-migration-convention.md`),
  file("docs/private/conventions/_index.md"),
  file(`${SHADCN}01-components.md`),
  file(".agents/skills/backend-persistence/SKILL.md"),
  file("docs/private/conventions/backend/sub/x.md"),
  file("docs/private/other.md"),
];

describe("which files are convention docs", () => {
  test("a reference, a nested reference and an old doc are kept", () => {
    expect(isConventionDoc(file(`${PERSISTENCE}a.md`))).toBe(true);
    expect(isConventionDoc(file(`${SHADCN}08-shadcn/cli.md`))).toBe(true);
    expect(isConventionDoc(file("docs/private/conventions/backend/a.md"))).toBe(true);
  });

  test("SKILL.md, non-Markdown, symlinks, .claude skills and rules are dropped", () => {
    expect(isConventionDoc(file(".agents/skills/backend-persistence/SKILL.md"))).toBe(false);
    expect(isConventionDoc(file(`${PERSISTENCE}schema.json`))).toBe(false);
    expect(isConventionDoc({ ...file(`${PERSISTENCE}a.md`), mode: "SYMLINK" })).toBe(false);
    expect(isConventionDoc(file(".claude/skills/x/references/a.md"))).toBe(false);
    expect(isConventionDoc(file(".agents/rules/a.md"))).toBe(false);
    expect(isConventionDoc(file(".agents/skills/x/rules/a.md"))).toBe(false);
  });

  test("the area of a path is its skill's references folder or the old location", () => {
    expect(conventionArea(`${SHADCN}08-shadcn/cli.md`)).toBe(SHADCN);
    expect(conventionArea(SHADCN)).toBe(SHADCN);
    expect(conventionArea("docs/private/conventions/backend/a.md")).toBe(
      "docs/private/conventions/"
    );
    expect(conventionArea(".agents/skills/x/SKILL.md")).toBeNull();
  });
});

describe("file name titles", () => {
  test("a leading number goes, hyphens and underscores read as spaces", () => {
    expect(fileNameTitle(`${PERSISTENCE}62-flyway-migration-convention.md`)).toBe(
      "Flyway migration convention"
    );
    expect(fileNameTitle(`${PERSISTENCE}soft-delete.md`)).toBe("Soft delete");
    expect(fileNameTitle(`${SHADCN}08-shadcn/cli.md`)).toBe("Cli");
    expect(fileNameTitle(`${PERSISTENCE}native_query_rules.md`)).toBe("Native query rules");
  });
});

describe("the convention groups", () => {
  test("only the convention docs, in path order", () => {
    expect(conventionFiles(FILES).map((entry: ScopeFile) => entry.path)).toEqual([
      `${PERSISTENCE}62-flyway-migration-convention.md`,
      `${SHADCN}01-components.md`,
      `${SHADCN}08-shadcn/cli.md`,
      "docs/private/conventions/_index.md",
      "docs/private/conventions/backend/sub/x.md",
      "docs/private/conventions/frontend/01-a.md",
    ]);
  });

  /** Docs group by skill name, then the old location, each folder holding only its own docs. */
  test("skills by name, then the old location, each folder a group of its own docs", () => {
    expect(outline(conventionGroups(FILES))).toEqual([
      "backend-persistence",
      "  62-flyway-migration-convention.md",
      "frontend-ui",
      "  01-components.md",
      "08-shadcn/",
      "  cli.md",
      null,
      "  _index.md",
      "backend/sub/",
      "  x.md",
      "frontend/",
      "  01-a.md",
    ]);
  });

  test("a group carries its folder's repository path", () => {
    expect(conventionGroups(FILES)[2]?.folder).toBe(`${SHADCN}08-shadcn/`);
  });

  test("a folder's docs stay together when a nested folder sorts between them", () => {
    const groups = conventionGroups([
      file(`${PERSISTENCE}a.md`),
      file(`${PERSISTENCE}sub/x.md`),
      file(`${PERSISTENCE}z.md`),
    ]);
    expect(outline(groups)).toEqual(["backend-persistence", "  a.md", "  z.md", "sub/", "  x.md"]);
  });

  test("no docs give no groups", () => {
    expect(conventionGroups([file(".agents/rules/a.md")])).toEqual([]);
  });
});

describe("where a new doc starts", () => {
  test("in the open doc's folder, else in the skills folder", () => {
    expect(folderOf(`${SHADCN}08-shadcn/cli.md`)).toBe(`${SHADCN}08-shadcn/`);
    expect(folderOf("docs/private/conventions/_index.md")).toBe("docs/private/conventions/");
    expect(folderOf(null)).toBe(".agents/skills/");
    expect(folderOf(".agents/rules/a.md")).toBe(".agents/skills/");
  });
});

describe("where New file starts", () => {
  const OPEN = `${PERSISTENCE}62-flyway-migration-convention.md`;

  test("in the selected references folder, a nested one included", () => {
    expect(newFileFolder(SHADCN, OPEN, FILES)).toBe(SHADCN);
    expect(newFileFolder(`${SHADCN}08-shadcn/`, null, FILES)).toBe(`${SHADCN}08-shadcn/`);
  });

  test("never in the old location", () => {
    expect(newFileFolder("docs/private/conventions/frontend/", OPEN, FILES)).toBe(PERSISTENCE);
    expect(newFileFolder("docs/private/conventions/", null, FILES)).toBe(".agents/skills/");
  });

  test("with no folder selected, in the open doc's folder, else the skills folder", () => {
    expect(newFileFolder(null, OPEN, FILES)).toBe(PERSISTENCE);
    expect(newFileFolder(null, null, FILES)).toBe(".agents/skills/");
  });

  test("a selected folder the scope no longer delivers falls back to the open doc", () => {
    expect(newFileFolder(".agents/skills/removed/references/", OPEN, FILES)).toBe(PERSISTENCE);
  });

  test("a mounted pack starts at its skill name prefix unless the folder is one of its skills", () => {
    const kagi = { name: "kagi", mountPaths: ["projects/kagi"] };
    expect(mountNewFileFolder(".agents/skills/", kagi)).toBe(".agents/skills/kagi-");
    expect(mountNewFileFolder(PERSISTENCE, kagi)).toBe(".agents/skills/kagi-");
    expect(mountNewFileFolder(".agents/skills/kagi-api/references/", kagi)).toBe(
      ".agents/skills/kagi-api/references/"
    );
    expect(mountNewFileFolder(PERSISTENCE, null)).toBe(PERSISTENCE);
  });
});

describe("convention titles", () => {
  const docs = [
    file("docs/private/conventions/backend/a.md"),
    { ...file("docs/private/conventions/general/02-b.md"), versionId: "v-2" },
    { ...file(`${PERSISTENCE}62-flyway-migration-convention.md`), versionId: "v-3" },
  ];

  test("an old doc takes its version's frontmatter title, any other doc its file name's", () => {
    const titles = conventionTitles(docs, [
      { id: "c-1", versionId: "v-1", path: "backend/a.md", title: "Logging", sizeBytes: 1 },
      { id: "c-2", versionId: "v-2", path: "general/02-b.md", title: null, sizeBytes: 1 },
      // A pack's doc that a mounted pack replaces: same path, another version.
      { id: "c-3", versionId: "v-9", path: "general/02-b.md", title: "Replaced", sizeBytes: 1 },
      // A convention only a skill holds has no path in the tree.
      { id: "c-4", versionId: "v-1", path: null, title: "Skill only", sizeBytes: 1 },
    ]);
    expect([...titles]).toEqual([
      ["docs/private/conventions/backend/a.md", "Logging"],
      ["docs/private/conventions/general/02-b.md", "B"],
      [`${PERSISTENCE}62-flyway-migration-convention.md`, "Flyway migration convention"],
    ]);
  });

  test("without the server's list every doc has its file name's title", () => {
    expect(conventionTitles(docs).get("docs/private/conventions/backend/a.md")).toBe("A");
  });

  test("only the versions of old docs are asked for, once each", () => {
    expect(conventionVersionIds([...docs, file("docs/private/conventions/c.md")])).toEqual([
      "v-1",
      "v-2",
    ]);
    expect(conventionVersionIds([file(`${PERSISTENCE}a.md`)])).toEqual([]);
  });
});
