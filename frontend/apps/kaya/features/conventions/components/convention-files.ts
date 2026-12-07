/**
 * The convention docs of a scope: every delivered Markdown file under a
 * skill's `references/` folder, plus, while a pack still delivers them, the
 * docs under the old location `docs/private/conventions/`. Each skill's
 * `references/` folder and the old location are areas, the top folders of
 * the list; folders and files below them follow path order.
 */

import type { ScopeFile } from "@/features/scope/components/scope-files";
import type { MountRef } from "@/features/scope/components/mount-paths";
import type { ConventionListResponse } from "../schemas";
import { CONVENTIONS_PREFIX } from "@/features/links/components/links";

/** Where skills live; a new convention with no folder chosen starts here. */
export const SKILLS_PREFIX = ".agents/skills/";

/** The label of the old location's area, which goes once no pack delivers it. */
export const OLD_AREA_LABEL = "Old location, removed with the village pack";

const REFERENCES_AREA = /^\.agents\/skills\/([^/]+)\/references\//;
const MARKDOWN = ".md";

/** The docs of one folder, the folder's repository path ending with `/`. */
export type ConventionGroup = {
  folder: string;
  /** The folder below its area, such as `08-shadcn/`; the area's label for the area's own docs. */
  label: string;
  docs: ScopeFile[];
};

/**
 * The area a path lies in: `.agents/skills/<skill>/references/` or
 * `docs/private/conventions/`; null outside both. A folder path names the
 * area it is or lies in.
 */
export function conventionArea(path: string): string | null {
  const reference = REFERENCES_AREA.exec(path);
  if (reference) return reference[0];
  if (path.startsWith(CONVENTIONS_PREFIX)) return CONVENTIONS_PREFIX;
  return null;
}

/** Whether an area is the old location, which takes no new docs. */
export function isOldArea(area: string): boolean {
  return area === CONVENTIONS_PREFIX;
}

/** The label of an area's row: the skill's name, or the old location's label. */
export function areaLabel(area: string): string {
  const reference = REFERENCES_AREA.exec(area);
  return reference?.[1] ?? OLD_AREA_LABEL;
}

/** A regular Markdown file, not a symlink, whose path lies where `inArea` accepts it. */
function isMarkdownIn(file: ScopeFile, inArea: (path: string) => boolean): boolean {
  return file.mode !== "SYMLINK" && file.path.endsWith(MARKDOWN) && inArea(file.path);
}

/**
 * A convention in a skill: a regular Markdown file under
 * `.agents/skills/<skill>/references/`. The Path mapping page counts these
 * as the conventions, without the docs of the old location.
 */
export function isReferenceDoc(file: ScopeFile): boolean {
  return isMarkdownIn(file, (path: string) => REFERENCES_AREA.test(path));
}

/**
 * A listed doc: a regular Markdown file in an area. Symlinks are left out, so
 * a reference that only points at another file is not listed twice, and so
 * are `.claude/skills/` entries, which are links to the skills.
 */
export function isConventionDoc(file: ScopeFile): boolean {
  return isMarkdownIn(file, (path: string) => conventionArea(path) !== null);
}

/**
 * A title from a doc's file name, since references carry no title: the last
 * segment without `.md` and a leading number, hyphens and underscores read as
 * spaces, the first letter upper case. "62-flyway-migration-convention.md"
 * gives "Flyway migration convention".
 */
export function fileNameTitle(path: string): string {
  const name = path
    .slice(path.lastIndexOf("/") + 1)
    .replace(/\.md$/, "")
    .replace(/^\d+-/, "")
    .replace(/[-_]+/g, " ")
    .trim();
  return name.charAt(0).toUpperCase() + name.slice(1);
}

/** The scope's convention docs, in path order. */
export function conventionFiles(files: readonly ScopeFile[]): ScopeFile[] {
  return files
    .filter(isConventionDoc)
    .sort((left: ScopeFile, right: ScopeFile) =>
      left.path < right.path ? -1 : left.path > right.path ? 1 : 0
    );
}

/** A folder's place in the list: its area's rank and name, then its segments below the area. */
function folderOrder(folder: string): { rank: number; area: string; segments: string[] } {
  const area = conventionArea(folder);
  if (area === null) return { rank: 2, area: folder, segments: [] };
  const below = folder.slice(area.length).replace(/\/$/, "");
  return {
    rank: isOldArea(area) ? 1 : 0,
    area: areaLabel(area),
    segments: below === "" ? [] : below.split("/"),
  };
}

/**
 * Folders in list order: the skills' areas by skill name, then the old
 * location; inside an area each folder before the folders inside it. A
 * folder is a repository path, with or without its trailing `/`.
 */
export function compareFolders(left: string, right: string): number {
  const a = folderOrder(left.endsWith("/") ? left : `${left}/`);
  const b = folderOrder(right.endsWith("/") ? right : `${right}/`);
  if (a.rank !== b.rank) return a.rank - b.rank;
  if (a.area !== b.area) return a.area < b.area ? -1 : 1;
  for (let at = 0; at < Math.min(a.segments.length, b.segments.length); at += 1) {
    const one = a.segments[at] ?? "";
    const other = b.segments[at] ?? "";
    if (one !== other) return one < other ? -1 : 1;
  }
  return a.segments.length - b.segments.length;
}

/**
 * The docs grouped by folder, each folder holding only its own docs (a
 * nested folder is a group of its own), in list order and docs in path
 * order, so the list reads like the folder tree of each area.
 */
export function conventionGroups(files: readonly ScopeFile[]): ConventionGroup[] {
  const groups: ConventionGroup[] = [];
  for (const file of conventionFiles(files)) {
    const folder = file.path.slice(0, file.path.lastIndexOf("/") + 1);
    let group = groups.find((entry: ConventionGroup) => entry.folder === folder);
    if (!group) {
      const area = conventionArea(folder) ?? folder;
      const label = folder === area ? areaLabel(area) : folder.slice(area.length);
      group = { folder, label, docs: [] };
      groups.push(group);
    }
    group.docs.push(file);
  }
  return groups.sort((left: ConventionGroup, right: ConventionGroup) =>
    compareFolders(left.folder, right.folder)
  );
}

/** The folder of a doc, where "New file" starts; the skills folder when no doc is open. */
export function folderOf(path: string | null): string {
  if (path === null || conventionArea(path) === null) return SKILLS_PREFIX;
  return path.slice(0, path.lastIndexOf("/") + 1);
}

/**
 * Where "New file" starts: the chosen folder while it lies in a skill's
 * references and the scope still delivers docs in it, else the open doc's
 * folder. The old location takes no new docs.
 */
export function newFileFolder(
  selectedFolder: string | null,
  openPath: string | null,
  docs: readonly ScopeFile[]
): string {
  if (selectedFolder !== null) {
    const area = conventionArea(selectedFolder);
    if (
      area !== null &&
      !isOldArea(area) &&
      docs.some((file: ScopeFile) => file.path.startsWith(selectedFolder))
    ) {
      return selectedFolder;
    }
  }
  return folderOf(openPath);
}

/**
 * Where "New file" starts in a draft of a pack mounted in a folder: the
 * folder `newFileFolder` picked while it lies in one of the pack's skills,
 * else the start of a skill name in the pack's namespace, since a mounted
 * pack may add skills only as `<pack>-<name>`.
 */
export function mountNewFileFolder(folder: string, mount: MountRef | null): string {
  if (mount === null) return folder;
  const own = `${SKILLS_PREFIX}${mount.name}-`;
  return folder.startsWith(own) ? folder : own;
}

/**
 * The versions whose convention list the docs need: those that deliver docs
 * in the old location, the only docs with frontmatter titles on the server.
 * None once no pack delivers the old location, so the list is not asked for.
 */
export function conventionVersionIds(docs: readonly ScopeFile[]): string[] {
  return [
    ...new Set(
      docs
        .filter((file: ScopeFile) => file.path.startsWith(CONVENTIONS_PREFIX))
        .map((file: ScopeFile) => file.versionId)
    ),
  ];
}

/**
 * The title of each doc, by path: an old doc's frontmatter title from the
 * server's convention list, else the title of its file name. The list also
 * names docs a mounted pack overrides, so a row counts only for the version
 * that delivers the path.
 */
export function conventionTitles(
  docs: readonly ScopeFile[],
  rows: readonly ConventionListResponse[] = []
): Map<string, string> {
  const delivered = new Map(docs.map((file: ScopeFile) => [file.path, file.versionId]));
  const frontmatter = new Map<string, string>();
  for (const row of rows) {
    if (!row.path || !row.title) continue;
    const path = `${CONVENTIONS_PREFIX}${row.path}`;
    if (delivered.get(path) === row.versionId) frontmatter.set(path, row.title);
  }
  const titles = new Map<string, string>();
  for (const file of docs) {
    titles.set(file.path, frontmatter.get(file.path) ?? fileNameTitle(file.path));
  }
  return titles;
}
