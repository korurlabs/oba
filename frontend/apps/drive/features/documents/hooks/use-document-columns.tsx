"use client";

import { useMemo } from "react";
import { useLocale, useTranslations } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { useDownloadDocumentFile } from "@oba/shared/features/documents/hooks/use-documents";
import type { DocumentListItem } from "@oba/shared/features/documents/schemas";
import { Link } from "@oba/shared/libs/i18n/navigation";
import type { DataTableColumnMeta } from "@/components/data-table";
import { DocumentRowActions } from "@/features/document-folders/components/document-row-actions";
import { FileTypeTile } from "../components/file-type-tile";
import { PersonName } from "../components/person-name";
import { documentPageHref, formatFileSize } from "../lib/document-file";
import { useModifiedText } from "./use-modified-text";

const NAME_CLASS =
  "min-w-0 text-left text-[13px] leading-snug font-medium wrap-anywhere hover:underline";
const MONO_CLASS = "text-muted-foreground font-mono text-[11.5px] tabular-nums";

const WIDE: DataTableColumnMeta = { showFrom: "wide" };

/**
 * The columns of the library's files. The name takes the free width and
 * always shows in full; the others make way first when the list is narrow.
 */
export function useDocumentColumns() {
  const t = useTranslations("documents");
  const locale = useLocale();
  const { formatDateTime } = useDateFormat();
  const modifiedText = useModifiedText();
  const downloadFile = useDownloadDocumentFile();

  return useMemo<ColumnDef<DocumentListItem, unknown>[]>(
    () => [
      {
        id: "title",
        header: t("columns.title"),
        // For the keyboard; the row's click is for the mouse.
        cell: ({ row: { original: document } }) => {
          const href = documentPageHref(document);
          return (
            <div className="flex items-center gap-2.5">
              <FileTypeTile document={document} />
              {href === null ? (
                <button
                  type="button"
                  onClick={(event) => {
                    event.stopPropagation();
                    void downloadFile(document.id);
                  }}
                  className={`${NAME_CLASS} cursor-pointer`}
                >
                  {document.title}
                </button>
              ) : (
                <Link
                  href={href}
                  onClick={(event) => event.stopPropagation()}
                  className={NAME_CLASS}
                >
                  {document.title}
                </Link>
              )}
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
    [t, locale, formatDateTime, modifiedText, downloadFile]
  );
}
