"use client";

import { useDndContext, useDroppable } from "@dnd-kit/core";
import type { FolderPickerTarget } from "../components/folder-picker-dialog";
import { canMoveInto, type FolderDropData } from "../lib/folder-drop";

/**
 * Makes an element a place to drop a dragged folder or document: a folder
 * row, or a breadcrumb segment for an ancestor or the root (null). It only
 * takes the item when the move is allowed, so a folder dragged over its own
 * subtree finds no target. `isTarget` is true while the item hovers over it
 * and may land there.
 */
export function useFolderDropTarget(
  id: string,
  folderId: string | null,
  folders: readonly { id: string; parentId: string | null; name: string }[]
) {
  const { active } = useDndContext();
  const item = active?.data.current as FolderPickerTarget | undefined;
  const allowed = item !== undefined && canMoveInto(folders, item, folderId);
  const data: FolderDropData = { folderId };
  const { setNodeRef, isOver } = useDroppable({ id, data, disabled: !allowed });
  return { setNodeRef, isTarget: isOver && allowed };
}
