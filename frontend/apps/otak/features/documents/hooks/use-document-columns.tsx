"use client";

import { useMemo, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import type { CellContext, ColumnDef } from "@tanstack/react-table";
import { FileText, Folder } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { DocumentRowActions } from "@/features/document-folders/components/document-row-actions";
import { FolderRowActions } from "@/features/document-folders/components/folder-row-actions";
import { folderContentsText } from "@/features/document-folders/lib/folder-contents";
import { documentFolderHref } from "@/features/document-folders/lib/folder-tree";
import { FileTypeIcon } from "../components/file-type-icon";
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

/**
 * The name cell holds a minimum width, so the table never squeezes the column
 * that tells rows apart down to a few letters.
 */
const NAME_CELL_CLASS = "flex min-w-48 items-center gap-2";

const NAME_LINK_CLASS = "text-foreground min-w-0 truncate text-sm font-medium hover:underline";

/**
 * The document library table. The name takes the free width: a folder with
 * its icon and how many folders and documents sit directly in it, linking into
 * the folder, or a document linking to its page, or a stored file that
 * downloads, with an icon by its extension. A name cut short carries its full
 * text on hover. Then, for documents only, the relation, the legal entity that
 * issues it and the type, each empty where the document has none; for both the
 * last change and who made it; and the row's menu. The language, the file size
 * and the copies sent by mail live on the document's page, so the names keep
 * their room.
 */
export function useDocumentColumns() {
  const t = useTranslations("documents");
  const tTemplates = useTranslations("documentTemplates");
  const { formatDateTime } = useDateFormat();
  const editedText = useEditedText();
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
            <div className={NAME_CELL_CLASS}>
              <Folder className="text-primary size-4 shrink-0" aria-hidden="true" />
              <Link
                href={documentFolderHref(item.folder.id)}
                onClick={(event) => event.stopPropagation()}
                className={NAME_LINK_CLASS}
                title={item.folder.name}
              >
                {item.folder.name}
              </Link>
              <FolderContents
                text={folderContentsText(item.subfolderCount, item.folder.documentCount, t)}
              />
            </div>
          ) : isFileDocument(item.document) ? (
            <FileDocumentName document={item.document} onDownload={downloadFile} />
          ) : (
            <div className={NAME_CELL_CLASS}>
              <FileText className="text-muted-foreground size-4 shrink-0" aria-hidden="true" />
              <Link
                href={`/documents/${item.document.id}`}
                onClick={(event) => event.stopPropagation()}
                className={NAME_LINK_CLASS}
                title={item.document.title}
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
        id: "updatedAt",
        header: t("columns.updatedAt"),
        // Wide enough for "Today by" and a first and last name; a longer one is cut, and the
        // hover shows the exact time with the full name.
        size: 220,
        cell: ({ row }) => {
          const item = row.original.kind === "folder" ? row.original.folder : row.original.document;
          const exactTime = formatDateTime(item.updatedAt);
          const editor = item.updatedBy?.displayName;
          return (
            <span
              className="text-muted-foreground block truncate text-sm tabular-nums"
              title={editor ? t("edited.by", { time: exactTime, name: editor }) : exactTime}
            >
              {editedText(item.updatedAt, item.updatedBy)}
            </span>
          );
        },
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
    [t, tTemplates, formatDateTime, editedText, downloadFile]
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
    <div className={NAME_CELL_CLASS}>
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
        title={document.title}
      >
        {document.title}
      </button>
    </div>
  );
}

/**
 * How many folders and documents sit in a folder, next to its name. It gives
 * way first: it shrinks to nothing before the name loses a letter, and keeps
 * its full text on hover.
 */
function FolderContents({ text }: { text: string }) {
  return (
    <span
      className="text-muted-foreground min-w-0 shrink-1000 truncate text-xs tabular-nums"
      title={text}
    >
      {text}
    </span>
  );
}
