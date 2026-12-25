"use client";

import { useMemo, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import type { CellContext, ColumnDef } from "@tanstack/react-table";
import { FileText, Folder } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { getInitials } from "@oba/shared/lib/utils";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Avatar, AvatarFallback } from "@oba/ui/components/avatar";
import { DocumentRowActions } from "@/features/document-folders/components/document-row-actions";
import { FolderRowActions } from "@/features/document-folders/components/folder-row-actions";
import { folderContentsText } from "@/features/document-folders/lib/folder-contents";
import { documentFolderHref } from "@/features/document-folders/lib/folder-tree";
import { FileTypeIcon } from "../components/file-type-icon";
import { isEditableInOffice } from "../lib/document-file";
import type { DocumentLibraryRow } from "../lib/document-library-rows";
import {
  isFileDocument,
  type DocumentListItem,
  type DocumentUser,
} from "@oba/shared/features/documents/schemas";
import { useDownloadDocumentFile } from "@oba/shared/features/documents/hooks/use-documents";
import { useModifiedText } from "./use-modified-text";

type LibraryCell = CellContext<DocumentLibraryRow, unknown>;

/** The folder or the document behind a row, for the columns both fill. */
function rowItem(row: LibraryCell["row"]) {
  return row.original.kind === "folder" ? row.original.folder : row.original.document;
}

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
 * issues it and the type, each empty where the document has none; for both
 * when it last changed and who changed it, in two columns as a file library
 * shows them; and the row's menu. The language, the file size
 * and the copies sent by mail live on the document's page, so the names keep
 * their room.
 */
export function useDocumentColumns() {
  const t = useTranslations("documents");
  const tTemplates = useTranslations("documentTemplates");
  const { formatDateTime } = useDateFormat();
  const modifiedText = useModifiedText();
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
        // Fits "Yesterday 09:10" in every locale; the hover gives the exact date and time.
        size: 150,
        cell: ({ row }) => {
          const updatedAt = rowItem(row).updatedAt;
          return (
            <span
              className="text-muted-foreground block truncate text-sm tabular-nums"
              title={formatDateTime(updatedAt)}
            >
              {modifiedText(updatedAt)}
            </span>
          );
        },
      },
      {
        id: "updatedBy",
        header: t("columns.updatedBy"),
        // Fits the avatar and a first name with an initial, such as "Merthan T.".
        size: 170,
        cell: ({ row }) => (
          <ModifiedBy user={rowItem(row).updatedBy} unknownLabel={t("modified.unknownEditor")} />
        ),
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
    [t, tTemplates, formatDateTime, modifiedText, downloadFile]
  );
}

/**
 * The name of a stored file, with the icon of its extension. A Word or Excel
 * file the office editor opens links to the editor; any other file is a
 * button, so the keyboard reaches the download that the row's click starts
 * for the mouse.
 */
function FileDocumentName({
  document,
  onDownload,
}: {
  document: DocumentListItem;
  onDownload: (documentId: string) => Promise<void>;
}) {
  const icon = (
    <FileTypeIcon fileName={document.fileName} className="text-muted-foreground size-4 shrink-0" />
  );
  if (isEditableInOffice(document)) {
    return (
      <div className={NAME_CELL_CLASS}>
        {icon}
        <Link
          href={`/documents/${document.id}/edit`}
          onClick={(event) => event.stopPropagation()}
          className={NAME_LINK_CLASS}
          title={document.title}
        >
          {document.title}
        </Link>
      </div>
    );
  }
  return (
    <div className={NAME_CELL_CLASS}>
      {icon}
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

/**
 * The first name and the initial of the last name, "Merthan T.", so the column
 * stays narrow; a name of one word is kept whole.
 */
function shortName(displayName: string): string {
  const words = displayName.trim().split(/\s+/);
  const last = words[words.length - 1];
  return words.length > 1 && last ? `${words[0]} ${last.charAt(0)}.` : displayName.trim();
}

/**
 * Who changed a row last: initials and a short name, with the full name on
 * hover. A user who is gone, or a change nobody is recorded for, shows a dash.
 */
function ModifiedBy({ user, unknownLabel }: { user: DocumentUser | null; unknownLabel: string }) {
  const name = user?.displayName?.trim();
  if (!name) {
    return (
      <span className="text-muted-foreground text-sm" title={unknownLabel}>
        -
      </span>
    );
  }
  return (
    <div className="flex min-w-0 items-center gap-2" title={name}>
      <Avatar size="sm">
        <AvatarFallback className="font-medium">{getInitials(name)}</AvatarFallback>
      </Avatar>
      <span className="truncate text-sm">{shortName(name)}</span>
    </div>
  );
}
