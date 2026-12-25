import type { FolderPickerTarget } from "../components/folder-picker-dialog";
import { subtreeIdsOf } from "./folder-tree";

/** The fields of a folder the drop rules read; the full folder fits. */
type DropFolder = { id: string; parentId: string | null; name: string };

/** What a drop target says about itself: the folder it stands for, null for the library root. */
export type FolderDropData = { folderId: string | null };

/** The move a drop asks the server for. */
export type LibraryMove =
  | { kind: "folder"; folderId: string; parentId: string | null }
  | { kind: "document"; documentId: string; folderId: string | null };

/**
 * Whether a dragged folder or document may land in a folder, or the root for
 * null. A folder never lands in itself or its own subtree, the rule the move
 * dialog applies too, and a drop on the place an item already sits would
 * change nothing, so it is no target either.
 */
export function canMoveInto(
  folders: readonly DropFolder[],
  item: FolderPickerTarget,
  targetId: string | null
): boolean {
  if (item.kind === "document") return item.document.folderId !== targetId;
  if (item.folder.parentId === targetId) return false;
  return targetId === null || !subtreeIdsOf(folders, item.folder.id).has(targetId);
}

/**
 * The move a drop stands for, or null when the item was let go over no
 * target or over one it may not land in. A folder row and a breadcrumb
 * segment both name their folder in their drop data.
 */
export function resolveLibraryDrop(
  folders: readonly DropFolder[],
  item: FolderPickerTarget | undefined,
  target: FolderDropData | undefined
): LibraryMove | null {
  if (item === undefined || target === undefined) return null;
  if (!canMoveInto(folders, item, target.folderId)) return null;
  return item.kind === "folder"
    ? { kind: "folder", folderId: item.folder.id, parentId: target.folderId }
    : { kind: "document", documentId: item.document.id, folderId: target.folderId };
}
