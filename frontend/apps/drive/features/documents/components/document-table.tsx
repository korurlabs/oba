"use client";

import type { ComponentProps } from "react";
import { useTranslations } from "next-intl";
import type { DocumentListItem } from "@oba/shared/features/documents/schemas";
import { TableRow } from "@oba/ui/sky/table";
import { DataTable } from "@/components/data-table";
import { cn } from "@/lib/utils";
import { useDocumentColumns } from "../hooks/use-document-columns";
import { usePeriodLabel } from "../hooks/use-period-label";
import { useLibraryDrag } from "./document-library-dnd";
import { DocumentSelection } from "./document-name-cell";

export interface DocumentListProps {
  documents: readonly DocumentListItem[];
  /** The rows are of the page before while the next one loads. */
  isFetching: boolean;
  /** The file whose details show. */
  selectedId: string | null;
  onSelect: (document: DocumentListItem) => void;
  /** A double click, as a file library opens a file. */
  onOpen: (document: DocumentListItem) => void;
}

/** The files of the open folder, in groups by when they last changed. */
export function DocumentTable({
  documents,
  isFetching,
  selectedId,
  onSelect,
  onOpen,
}: DocumentListProps) {
  const t = useTranslations("documents");
  const columns = useDocumentColumns();
  const periodLabel = usePeriodLabel();

  return (
    <DocumentSelection value={{ selectedId, onSelect }}>
      <DataTable
        label={t("tableLabel")}
        columns={columns}
        data={documents}
        isFetching={isFetching}
        getRowId={(document) => document.id}
        groupLabel={(document) => periodLabel(document.updatedAt)}
        onRowClick={onSelect}
        renderRow={(document, props) => (
          <DocumentRow
            {...props}
            document={document}
            selected={document.id === selectedId}
            onDoubleClick={() => onOpen(document)}
          />
        )}
      />
    </DocumentSelection>
  );
}

/** A row that drags its file onto a folder. */
function DocumentRow({
  document,
  selected,
  className,
  ...props
}: { document: DocumentListItem; selected: boolean } & ComponentProps<typeof TableRow>) {
  const drag = useLibraryDrag({ kind: "document", document }, []);
  return (
    <TableRow
      {...props}
      {...drag.props}
      className={cn(
        className,
        "relative",
        selected && "bg-selected hover:bg-selected",
        drag.isDragging && "opacity-50"
      )}
    />
  );
}
