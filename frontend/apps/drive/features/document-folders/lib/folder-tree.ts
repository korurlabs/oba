import type { DocumentFolder } from "../schemas";

/** The fields of a folder the tree reads; the full folder fits. */
type TreeFolder = Pick<DocumentFolder, "id" | "parentId" | "name">;

/**
 * Orders folders by name with case ignored, as the server's sibling names are
 * unique with case ignored. The id breaks a tie so the order never jumps.
 */
export function compareFolderNames(a: TreeFolder, b: TreeFolder): number {
  const byName = a.name.localeCompare(b.name, undefined, { sensitivity: "base" });
  if (byName !== 0) return byName;
  return a.id < b.id ? -1 : a.id > b.id ? 1 : 0;
}

/** The folders directly below `parentId` (null for the root), by name. */
export function childrenOf<T extends TreeFolder>(
  folders: readonly T[],
  parentId: string | null
): T[] {
  return folders.filter((folder) => folder.parentId === parentId).sort(compareFolderNames);
}

/** How many folders sit directly below each folder, by its id; a folder with none is absent. */
export function subfolderCountsOf(folders: readonly TreeFolder[]): Map<string, number> {
  const counts = new Map<string, number>();
  for (const folder of folders) {
    if (folder.parentId !== null) {
      counts.set(folder.parentId, (counts.get(folder.parentId) ?? 0) + 1);
    }
  }
  return counts;
}

/**
 * The ancestors of a folder from the root down, the folder itself left out.
 * The walk stops at a parent the list does not hold, and at a cycle, so a
 * stale list never loops.
 */
export function ancestorsOf<T extends TreeFolder>(folders: readonly T[], folderId: string): T[] {
  const byId = new Map(folders.map((folder) => [folder.id, folder]));
  const chain: T[] = [];
  const seen = new Set<string>([folderId]);
  let parentId = byId.get(folderId)?.parentId ?? null;
  while (parentId !== null && !seen.has(parentId)) {
    const parent = byId.get(parentId);
    if (!parent) break;
    chain.unshift(parent);
    seen.add(parent.id);
    parentId = parent.parentId;
  }
  return chain;
}

/** Every folder with its full path, such as "Sales / Contracts", by path. */
export function folderPaths(folders: readonly TreeFolder[]): { id: string; path: string }[] {
  return folders
    .map((folder) => ({
      id: folder.id,
      path: [...ancestorsOf(folders, folder.id), folder].map(({ name }) => name).join(" / "),
    }))
    .sort((a, b) => a.path.localeCompare(b.path));
}

/**
 * The ids of a folder and every folder below it, at any depth. A folder
 * cannot move into this set, as that would make a cycle.
 */
export function subtreeIdsOf(folders: readonly TreeFolder[], folderId: string): Set<string> {
  const ids = new Set<string>([folderId]);
  const pending = [folderId];
  while (pending.length > 0) {
    const parentId = pending.pop();
    for (const folder of folders) {
      if (folder.parentId === parentId && !ids.has(folder.id)) {
        ids.add(folder.id);
        pending.push(folder.id);
      }
    }
  }
  return ids;
}

/**
 * Where a folder opens: the documents list narrowed to it, or the root of
 * the library for null. The id is encoded, as it comes from the URL too.
 */
export function documentFolderHref(folderId: string | null): string {
  return folderId === null ? "/documents" : `/documents?folder=${encodeURIComponent(folderId)}`;
}
