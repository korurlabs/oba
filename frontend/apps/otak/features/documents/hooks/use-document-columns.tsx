"use client";

import { useMemo, type ReactNode } from "react";
import { useLocale, useTranslations } from "next-intl";
import type { CellContext, ColumnDef } from "@tanstack/react-table";
import { FileText, Folder } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { DocumentRowActions } from "@/features/document-folders/components/document-row-actions";
import { FolderRowActions } from "@/features/document-folders/components/folder-row-actions";
import { folderContentsText } from "@/features/document-folders/lib/folder-contents";
import { documentFolderHref } from "@/features/document-folders/lib/folder-tree";
import { FileTypeIcon } from "../components/file-type-icon";
import { formatFileSize } from "../lib/document-file";
import type { DocumentLibraryRow } from "../lib/document-library-rows";
import { isFileDocument, type DocumentListItem } from "../schemas";
import { useDownloadDocumentFile } from "./use-documents";
import { useEditedText } from "./use-edited-text";

type LibraryCell = CellContext<DocumentLibraryRow, unknown>;

/** A cell only a document fills; a folder row leaves it blank, as a file library does. */
function documentCell(render: (document: DocumentListItem) => ReactNode) {
  return ({ row }: LibraryCell) =>
    row.original.kind === "document" ? render(row.original.document) : null;
}

const NAME_LINK_CLASS = "text-foreground min-w-0 truncate text-sm font-medium hover:underline";

/**
 * The document library table. The name takes the free width: a folder with
 * its icon and how many folders and documents sit directly in it, linking into the folder, or a
 * document linking to its page, or a stored file that downloads, with an icon
 * by its extension. Then, for documents only, the relation, the legal entity
 * that issues it, the type, the language and the size of a stored file, each
 * empty where the document has none; for both the last
 * change and who made it; for documents how many times a PDF copy of it
 * went out with a mail; and the row's menu.
 */
export function useDocumentColumns() {
  const t = useTranslations("documents");
  const tTemplates = useTranslations("documentTemplates");
  const { formatDateTime } = useDateFormat();
  const editedText = useEditedText();
  const locale = useLocale();
  const downloadFile = useDownloadDocumentFile();

  return useMemo<ColumnDef<DocumentLibraryRow, unknown>[]>(
    () => [
      {
        id: "title",
        header: t("columns.title"),
        // A link, so the keyboard reaches the folder or the page; the row's click is for the mouse.
        cell: ({ row }) => {
          const item = row.original;
          return item.kind === "folder" ? (
            <div className="flex min-w-0 items-center gap-2">
              <Folder className="text-primary size-4 shrink-0" aria-hidden="true" />
              <Link
                href={documentFolderHref(item.folder.id)}
                onClick={(event) => event.stopPropagation()}
                className={NAME_LINK_CLASS}
              >
                {item.folder.name}
              </Link>
              <span className="text-muted-foreground shrink-0 text-xs tabular-nums">
                {folderContentsText(item.subfolderCount, item.folder.documentCount, t)}
              </span>
            </div>
          ) : isFileDocument(item.document) ? (
            <FileDocumentName document={item.document} onDownload={downloadFile} />
          ) : (
            <div className="flex min-w-0 items-center gap-2">
              <FileText className="text-muted-foreground size-4 shrink-0" aria-hidden="true" />
              <Link
                href={`/documents/${item.document.id}`}
                onClick={(event) => event.stopPropagation()}
                className={NAME_LINK_CLASS}
              >
                {item.document.title}
              </Link>
            </div>
          );
        },
        meta: { flex: true },
      },
      {
        id: "relation",
        header: t("columns.relation"),
        size: 180,
        cell: documentCell((document) =>
          isFileDocument(document) ? null : (
            <span className="block truncate text-sm">
              {document.relationName ?? (
                <span className="text-muted-foreground">{t("noRelation")}</span>
              )}
            </span>
          )
        ),
      },
      {
        id: "legalEntity",
        header: t("columns.legalEntity"),
        size: 160,
        cell: documentCell((document) => (
          <span className="block truncate text-sm">{document.legalEntityShortName}</span>
        )),
      },
      {
        id: "type",
        header: t("columns.type"),
        size: 130,
        cell: documentCell((document) => (
          <span className="block truncate text-sm">
            {document.type && tTemplates(`types.${document.type}`)}
          </span>
        )),
      },
      {
        id: "language",
        header: t("columns.language"),
        size: 110,
        cell: documentCell((document) => (
          <span className="text-muted-foreground block truncate text-sm">
            {document.language && tTemplates(`languages.${document.language}`)}
          </span>
        )),
      },
      {
        id: "fileSize",
        header: t("columns.fileSize"),
        size: 100,
        meta: { align: "right" },
        cell: documentCell((document) => (
          <span className="text-muted-foreground block text-right text-sm tabular-nums">
            {document.fileSize !== null && formatFileSize(document.fileSize, locale)}
          </span>
        )),
      },
      {
        id: "updatedAt",
        header: t("columns.updatedAt"),
        size: 190,
        cell: ({ row }) => {
          const item = row.original.kind === "folder" ? row.original.folder : row.original.document;
          return (
            <span
              className="text-muted-foreground block truncate text-sm tabular-nums"
              title={formatDateTime(item.updatedAt)}
            >
              {editedText(item.updatedAt, item.updatedBy)}
            </span>
          );
        },
      },
      {
        id: "snapshotCount",
        header: t("columns.snapshotCount"),
        size: 90,
        meta: { align: "right" },
        cell: documentCell((document) => (
          <span className="block text-right text-sm tabular-nums">{document.snapshotCount}</span>
        )),
      },
      {
        id: "actions",
        header: () => <span className="sr-only">{t("columns.actions")}</span>,
        size: 52,
        cell: ({ row }) =>
          row.original.kind === "folder" ? (
            <FolderRowActions folder={row.original.folder} />
          ) : (
            <DocumentRowActions document={row.original.document} />
          ),
      },
    ],
    [t, tTemplates, formatDateTime, editedText, locale, downloadFile]
  );
}

/**
 * The name of a stored file, with the icon of its extension. A button, so the
 * keyboard reaches the download that the row's click starts for the mouse.
 */
function FileDocumentName({
  document,
  onDownload,
}: {
  document: DocumentListItem;
  onDownload: (documentId: string) => Promise<void>;
}) {
  return (
    <div className="flex min-w-0 items-center gap-2">
      <FileTypeIcon
        fileName={document.fileName}
        className="text-muted-foreground size-4 shrink-0"
      />
      <button
        type="button"
        onClick={(event) => {
          event.stopPropagation();
          void onDownload(document.id);
        }}
        className={`${NAME_LINK_CLASS} cursor-pointer text-left`}
      >
        {document.title}
      </button>
    </div>
  );
}
