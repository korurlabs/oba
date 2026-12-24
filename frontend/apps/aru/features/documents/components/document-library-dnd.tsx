"use client";

import { useState, type ComponentProps, type ReactNode } from "react";
import { createPortal } from "react-dom";
import {
  DndContext,
  DragOverlay,
  MouseSensor,
  TouchSensor,
  pointerWithin,
  useDraggable,
  useSensor,
  useSensors,
  type DragEndEvent,
  type DragStartEvent,
} from "@dnd-kit/core";
import { FileText, Folder } from "lucide-react";
import { TableRow } from "@oba/ui/sky/table";
import { cn } from "@/lib/utils";
import type { FolderPickerTarget } from "@/features/document-folders/components/folder-picker-dialog";
import {
  useAssignDocumentFolder,
  useMoveDocumentFolder,
} from "@/features/document-folders/hooks/use-document-folders";
import { useFolderDropTarget } from "@/features/document-folders/hooks/use-folder-drop-target";
import {
  resolveLibraryDrop,
  type FolderDropData,
} from "@/features/document-folders/lib/folder-drop";
import type { DocumentFolder } from "@/features/document-folders/schemas";
import { documentLibraryRowId, type DocumentLibraryRow } from "../lib/document-library-rows";
import { ownDomDragListeners } from "../lib/row-drag-listeners";

/** How far the pointer moves before a press on a row becomes a drag, so a click still opens it. */
const DRAG_ACTIVATION_DISTANCE_PX = 8;
/** How long a finger rests on a row before it drags, so a swipe still scrolls the list. */
const TOUCH_DRAG_DELAY_MS = 250;
const TOUCH_DRAG_TOLERANCE_PX = 5;

/**
 * Swallows the click the browser fires when the mouse is let go over the
 * row the drag started on, which would otherwise open or download it.
 */
function swallowNextClick() {
  const swallow = (event: MouseEvent) => {
    event.preventDefault();
    event.stopPropagation();
  };
  window.addEventListener("click", swallow, { capture: true, once: true });
  // A drop that ends away from its row fires no click; the guard must not catch a later one.
  window.setTimeout(() => window.removeEventListener("click", swallow, { capture: true }), 0);
}

/**
 * The library's drag and drop: a folder or document row dragged onto a
 * folder row, or onto a step of the breadcrumb, moves there with the same
 * requests the move dialog sends, and the same toasts. Only the mouse and
 * touch drag; the keyboard moves through the row menu. The drag runs on
 * pointer events, so it never mixes with files dropped from the desktop.
 */
export function DocumentLibraryDnd({
  folders,
  children,
}: {
  folders: readonly DocumentFolder[];
  children: ReactNode;
}) {
  const moveFolder = useMoveDocumentFolder();
  const assignFolder = useAssignDocumentFolder();
  const [dragged, setDragged] = useState<FolderPickerTarget | null>(null);
  const sensors = useSensors(
    useSensor(MouseSensor, { activationConstraint: { distance: DRAG_ACTIVATION_DISTANCE_PX } }),
    useSensor(TouchSensor, {
      activationConstraint: { delay: TOUCH_DRAG_DELAY_MS, tolerance: TOUCH_DRAG_TOLERANCE_PX },
    })
  );

  const onDragStart = (event: DragStartEvent) =>
    setDragged((event.active.data.current as FolderPickerTarget | undefined) ?? null);

  const onDragEnd = (event: DragEndEvent) => {
    setDragged(null);
    swallowNextClick();
    const move = resolveLibraryDrop(
      folders,
      event.active.data.current as FolderPickerTarget | undefined,
      event.over?.data.current as FolderDropData | undefined
    );
    if (move?.kind === "folder") {
      moveFolder.mutate({ folderId: move.folderId, data: { parentId: move.parentId } });
    } else if (move?.kind === "document") {
      assignFolder.mutate({ documentId: move.documentId, data: { folderId: move.folderId } });
    }
  };

  return (
    <DndContext
      sensors={sensors}
      // The target is what the pointer is over, not what the dragged row's box overlaps most.
      collisionDetection={pointerWithin}
      onDragStart={onDragStart}
      onDragEnd={onDragEnd}
      onDragCancel={() => setDragged(null)}
    >
      {children}
      {/* Drawn on the body, as a panel's backdrop filter would offset a fixed overlay inside it. */}
      {dragged !== null &&
        createPortal(
          <DragOverlay dropAnimation={null}>
            <DraggedChip item={dragged} />
          </DragOverlay>,
          document.body
        )}
    </DndContext>
  );
}

/** The name that follows the pointer while a row is dragged. */
function DraggedChip({ item }: { item: FolderPickerTarget }) {
  const Icon = item.kind === "folder" ? Folder : FileText;
  return (
    <div className="bg-card flex w-max max-w-xs items-center gap-2 rounded-md border px-3 py-2 text-sm font-medium shadow-md">
      <Icon className="text-primary size-4 shrink-0" aria-hidden="true" />
      <span className="truncate">
        {item.kind === "folder" ? item.folder.name : item.document.title}
      </span>
    </div>
  );
}

/**
 * A row of the library table that can be dragged; a folder row also takes a
 * dragged item and is marked while it would. The row keeps the click and the
 * cells the table gives it.
 */
export function DraggableLibraryRow({
  row,
  folders,
  props,
}: {
  row: DocumentLibraryRow;
  folders: readonly DocumentFolder[];
  props: ComponentProps<typeof TableRow>;
}) {
  const id = documentLibraryRowId(row);
  const item: FolderPickerTarget =
    row.kind === "folder"
      ? { kind: "folder", folder: row.folder }
      : { kind: "document", document: row.document };
  const drag = useDraggable({ id, data: item });
  const drop = useFolderDropTarget(
    `row:${id}`,
    row.kind === "folder" ? row.folder.id : null,
    // A document row is never a target: no folder can be dropped into a document.
    row.kind === "folder" ? folders : []
  );

  return (
    <TableRow
      {...props}
      ref={(node: HTMLTableRowElement | null) => {
        drag.setNodeRef(node);
        if (row.kind === "folder") drop.setNodeRef(node);
      }}
      // Only the listeners: the keyboard moves through the row menu, so the
      // row keeps its table role instead of the button role a draggable gets.
      // A press in the row's portalled menu or dialogs must not drag the row.
      {...ownDomDragListeners(drag.listeners)}
      // The links in a row would start the browser's own drag of their address.
      onDragStart={(event) => event.preventDefault()}
      className={cn(
        props.className,
        drag.isDragging && "opacity-50",
        row.kind === "folder" && drop.isTarget && "bg-primary/10 ring-primary ring-2 ring-inset"
      )}
    />
  );
}
