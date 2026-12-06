import { describe, expect, test } from "bun:test";

import { isReferenceDoc } from "@/features/conventions/components/convention-files";
import type { ScopeFile } from "@/features/scope/components/scope-files";

import type { PathMappingResponse } from "../schemas";
import { PATH_MAPPING_ROWS } from "../schemas/path-mapping-rows.fixture";
import { conventionRow, withConventionRow } from "./convention-row";

function file(path: string, mode: ScopeFile["mode"] = "FILE"): ScopeFile {
  return {
    path,
    mode,
    sha256: null,
    size: null,
    target: null,
    alwaysOn: null,
    versionId: "v-1",
    ownerId: "o-1",
  };
}

const FILES: ScopeFile[] = [
  file(".agents/skills/backend-persistence/references/62-flyway-migration-convention.md"),
  file(".agents/skills/frontend-ui/references/08-shadcn/cli.md"),
  file(".agents/skills/frontend-ui/references/08-shadcn/logo.svg"),
  file(".agents/skills/frontend-ui/references/linked.md", "SYMLINK"),
  file(".agents/skills/frontend-ui/SKILL.md"),
  file(".claude/skills/frontend-ui/references/a.md"),
  file("docs/private/conventions/backend/api.md"),
  file(".agents/rules/a.md"),
];

describe("isReferenceDoc", () => {
  test("keeps regular Markdown under a skill's references/, nested folders included", () => {
    expect(FILES.filter(isReferenceDoc).map((entry: ScopeFile) => entry.path)).toEqual([
      ".agents/skills/backend-persistence/references/62-flyway-migration-convention.md",
      ".agents/skills/frontend-ui/references/08-shadcn/cli.md",
    ]);
  });
});

describe("withConventionRow", () => {
  test("puts the conventions row just before the old location's row", () => {
    const rows = withConventionRow(PATH_MAPPING_ROWS, FILES);
    expect(rows).toHaveLength(PATH_MAPPING_ROWS.length + 1);
    const old = rows.findIndex(
      (row: PathMappingResponse) => row.kind === "CONVENTION" && !row.part
    );
    expect(rows[old - 1]).toMatchObject({
      kind: "CONVENTION",
      part: "REFERENCE",
      pathPattern: ".agents/skills/<name>/references/<path>.md",
      mountedPattern: ".agents/skills/<pack>-<name>/references/<path>.md",
      formats: ["MARKDOWN"],
      executable: false,
    });
  });

  test("counts what the Conventions page lists from skill references, never the old docs", () => {
    expect(conventionRow(FILES).count).toBe(FILES.filter(isReferenceDoc).length);
    expect(conventionRow(FILES).count).toBe(2);
    expect(conventionRow([file("docs/private/conventions/a.md")]).count).toBe(0);
  });

  test("without files the count is unknown", () => {
    expect(conventionRow(null).count).toBeNull();
  });

  test("goes last when the server sends no convention row, and leaves the server's rows alone", () => {
    const without = PATH_MAPPING_ROWS.filter(
      (row: PathMappingResponse) => row.kind !== "CONVENTION"
    );
    const rows = withConventionRow(without, FILES);
    expect(rows.at(-1)?.part).toBe("REFERENCE");
    expect(without.some((row: PathMappingResponse) => row.kind === "CONVENTION")).toBe(false);
  });
});
