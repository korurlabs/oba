/**
 * The conventions row of the path mapping. Conventions are Markdown files in
 * a skill's `references/` folder, which the server counts together with every
 * other file of a skill as one reference row. The web holds the scope's files
 * already, so it adds a row of its own that counts the conventions with the
 * Conventions page's own rule, and the two pages cannot disagree.
 */

import { isReferenceDoc } from "@/features/conventions/components/convention-files";
import type { ScopeFile } from "@/features/scope/components/scope-files";

import type { PathMappingResponse } from "../schemas";

/**
 * The row the web adds. The server never sends kind CONVENTION with part
 * REFERENCE, so the pair names this row alone.
 */
export function conventionRow(files: readonly ScopeFile[] | null): PathMappingResponse {
  return {
    kind: "CONVENTION",
    part: "REFERENCE",
    placement: null,
    link: null,
    pathPattern: ".agents/skills/<name>/references/<path>.md",
    mountedPattern: ".agents/skills/<pack>-<name>/references/<path>.md",
    formats: ["MARKDOWN"],
    executable: false,
    note: null,
    count: files === null ? null : files.filter(isReferenceDoc).length,
  };
}

/**
 * The server's rows with the conventions row before the server's convention
 * row, the old location, so the two read together; at the end when the
 * server sends no convention row. The count reads the files, not the server,
 * so it shows even for a scope too large for the server to count; without
 * files (no scope chosen) it is null like every other count.
 */
export function withConventionRow(
  rows: readonly PathMappingResponse[],
  files: readonly ScopeFile[] | null
): PathMappingResponse[] {
  const added = conventionRow(files);
  const at = rows.findIndex(
    (row: PathMappingResponse) => row.kind === "CONVENTION" && row.part !== "REFERENCE"
  );
  if (at === -1) return [...rows, added];
  return [...rows.slice(0, at), added, ...rows.slice(at)];
}
