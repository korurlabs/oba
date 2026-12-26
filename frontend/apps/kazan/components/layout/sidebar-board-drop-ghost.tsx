"use client";

import { cn } from "@/lib/utils";
import type { BoardListWithChildrenResponse } from "@/features/boards/schemas";

/** Marks the landing preview, so a pointer over it still counts as a drop inside its target row. */
export const TREE_GHOST_ATTRIBUTE = "data-tree-ghost";

interface SidebarBoardDropGhostProps {
  board: BoardListWithChildrenResponse;
  /**
   * `preview` is the muted row shown where the board lands, under the row it
   * would become a child of; `overlay` is the row that follows the pointer.
   */
  variant: "preview" | "overlay";
  /** Preview only: the row the board lands in. */
  targetId?: string;
}

/**
 * A board row without controls, drawn while a board is dragged in the
 * sidebar tree. It is hidden from assistive tech, since it only mirrors the
 * dragged row and takes no input.
 */
export function SidebarBoardDropGhost({ board, variant, targetId }: SidebarBoardDropGhostProps) {
  const isPreview = variant === "preview";

  return (
    <div
      aria-hidden="true"
      {...(isPreview && targetId ? { [TREE_GHOST_ATTRIBUTE]: targetId } : {})}
      className={cn(
        "flex items-center select-none",
        isPreview
          ? "sky-tree-item text-muted-foreground opacity-60"
          : "bg-background rounded-sm border px-2 shadow-lg"
      )}
    >
      {/* Built as a row is, so the name lines up with real rows */}
      <span className="sky-tree-row flex min-w-0 flex-1 items-center">
        <span className="min-w-0 flex-1 wrap-break-word">{board.name}</span>
      </span>
    </div>
  );
}
