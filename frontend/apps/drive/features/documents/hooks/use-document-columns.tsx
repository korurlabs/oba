"use client";

import { useMemo } from "react";
import { useLocale, useTranslations } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import type { DocumentListItem } from "@oba/shared/features/documents/schemas";
import type { DataTableColumnMeta } from "@/components/data-table";
import { cn } from "@/lib/utils";
import { DocumentRowActions } from "@/features/document-folders/components/document-row-actions";
import type { DocumentListProps } from "../components/document-table";
import { FileTypeTile } from "../components/file-type-tile";
import { PersonName } from "../components/person-name";
import { formatFileSize } from "../lib/document-file";
import { useModifiedText } from "./use-modified-text";

const MONO_CLASS = "text-muted-foreground font-mono text-[11.5px] tabular-nums";

const WIDE: DataTableColumnMeta = { showFrom: "wide" };

/**
 * The columns of the library's files. The name takes the free width and
 * always shows in full; the others make way first when the list is narrow.
 */
export function useDocumentColumns({
  selectedId,
  onSelect,
}: Pick<DocumentListProps, "selectedId" | "onSelect">) {
  const t = useTranslations("documents");
  const locale = useLocale();
  const { formatDateTime } = useDateFormat();
  const modifiedText = useModifiedText();

  return useMemo<ColumnDef<DocumentListItem, unknown>[]>(
    () => [
      {
        id: "title",
        header: t("columns.title"),
        // For the keyboard; the row's click is for the mouse.
        cell: ({ row: { original: document } }) => {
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
        },
        meta: { flex: true },
      },
      {
        id: "updatedBy",
        header: t("columns.updatedBy"),
        size: 116,
        cell: ({ row }) => (
          <PersonName user={row.original.updatedBy} unknownLabel={t("modified.unknownEditor")} />
        ),
        meta: WIDE,
      },
      {
        id: "updatedAt",
        header: t("columns.updatedAt"),
        size: 104,
        cell: ({ row }) => (
          <span className={MONO_CLASS} title={formatDateTime(row.original.updatedAt)}>
            {modifiedText(row.original.updatedAt)}
          </span>
        ),
      },
      {
        id: "size",
        header: t("columns.size"),
        size: 72,
        cell: ({ row: { original: document } }) => (
          <span className={`${MONO_CLASS} whitespace-nowrap`}>
            {document.fileSize !== null && formatFileSize(document.fileSize, locale)}
          </span>
        ),
        meta: { ...WIDE, align: "right" },
      },
      {
        id: "relation",
        header: t("columns.relation"),
        size: 170,
        cell: ({ row: { original: document } }) =>
          document.relationName ?? (
            <span className="text-muted-foreground">
              {t(document.relationId === null ? "notLinked" : "noRelation")}
            </span>
          ),
        meta: { showFrom: "widest" },
      },
      {
        id: "actions",
        header: () => <span className="sr-only">{t("columns.actions")}</span>,
        size: 44,
        cell: ({ row }) => <DocumentRowActions document={row.original} />,
      },
    ],
    [t, locale, formatDateTime, modifiedText, selectedId, onSelect]
  );
}
