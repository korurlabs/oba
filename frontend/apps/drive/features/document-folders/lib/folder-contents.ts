/**
 * What a folder row says it holds: its direct subfolders and its direct
 * documents, either left out at zero, and "Empty" only when both are zero.
 * A folder that only groups other folders, such as one per company, then
 * reads as full rather than as "No documents". `t` is the `documents`
 * translator.
 */
export function folderContentsText(
  subfolders: number,
  documents: number,
  t: (key: string, values?: Record<string, number>) => string
): string {
  if (subfolders === 0 && documents === 0) return t("folders.contents.empty");
  if (documents === 0) return t("folders.contents.folders", { count: subfolders });
  if (subfolders === 0) return t("folders.contents.documents", { count: documents });
  return t("folders.contents.both", { folders: subfolders, documents });
}
