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

/** The files of the open folder, in groups by when they last changed. */
export function DocumentTable({
  documents,
  isFetching,
  onOpen,
}: {
  documents: readonly DocumentListItem[];
  /** The rows are of the page before while the next one loads. */
  isFetching: boolean;
  onOpen: (document: DocumentListItem) => void;
}) {
  const t = useTranslations("documents");
  const columns = useDocumentColumns();
  const periodLabel = usePeriodLabel();

  return (
    <DataTable
      label={t("tableLabel")}
      columns={columns}
      data={documents}
      isFetching={isFetching}
      getRowId={(document) => document.id}
      groupLabel={(document) => periodLabel(document.updatedAt)}
      onRowClick={onOpen}
      renderRow={(document, props) => <DocumentRow document={document} {...props} />}
    />
  );
}

/** A row that drags its file onto a folder. */
function DocumentRow({
  document,
  className,
  ...props
}: { document: DocumentListItem } & ComponentProps<typeof TableRow>) {
  const drag = useLibraryDrag({ kind: "document", document }, []);
  return (
    <TableRow
      {...props}
      {...drag.props}
      className={cn(className, drag.isDragging && "opacity-50")}
    />
  );
}
