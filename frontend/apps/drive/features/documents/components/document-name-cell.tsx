"use client";

import { createContext, useContext } from "react";
import type { DocumentListItem } from "@oba/shared/features/documents/schemas";
import { cn } from "@/lib/utils";
import type { DocumentListProps } from "./document-table";
import { FileTypeTile } from "./file-type-tile";

/**
 * The selection of the list around a name. The columns must not depend on it:
 * the table mounts every cell anew when they change, which takes the focus from
 * the name and closes an open menu.
 */
export const DocumentSelection = createContext<Pick<DocumentListProps, "selectedId" | "onSelect">>({
  selectedId: null,
  onSelect: () => undefined,
});

/** The name of a file in the list, which selects it for the keyboard; the row's click is for the mouse. */
export function DocumentNameCell({ document }: { document: DocumentListItem }) {
  const { selectedId, onSelect } = useContext(DocumentSelection);
  const selected = document.id === selectedId;
  return (
    <div className="flex items-center gap-2.5">
      {/* In a cell, as marks on the row itself would add an empty column to the table. */}
      {selected && <span className="corner-marks pointer-events-none absolute inset-0" />}
      <FileTypeTile document={document} />
      <button
        type="button"
        aria-pressed={selected}
        onClick={(event) => {
          event.stopPropagation();
          onSelect(document);
        }}
        className={cn(
          "min-w-0 cursor-pointer text-left leading-snug wrap-anywhere",
          selected ? "font-semibold" : "font-medium"
        )}
      >
        {document.title}
      </button>
    </div>
  );
}
