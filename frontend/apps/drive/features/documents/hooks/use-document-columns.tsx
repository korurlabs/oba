"use client";

import { useMemo, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import type { CellContext, ColumnDef } from "@tanstack/react-table";
import { FileText } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { getInitials } from "@oba/shared/lib/utils";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Avatar, AvatarFallback } from "@oba/ui/components/avatar";
import { DocumentRowActions } from "@/features/document-folders/components/document-row-actions";
import { FileTypeIcon } from "../components/file-type-icon";
import { isEditableInOffice } from "../lib/document-file";
import {
  isFileDocument,
  type DocumentListItem,
  type DocumentUser,
} from "@oba/shared/features/documents/schemas";
import { useDownloadDocumentFile } from "@oba/shared/features/documents/hooks/use-documents";
import { useModifiedText } from "./use-modified-text";

/** A cell of a document's row. */
function documentCell(render: (document: DocumentListItem) => ReactNode) {
  return ({ row }: CellContext<DocumentListItem, unknown>) => render(row.original);
}

/**
 * The name cell holds a minimum width, so the table never squeezes the column
 * that tells rows apart down to a few letters.
 */
const NAME_CELL_CLASS = "flex min-w-48 items-center gap-2";

const NAME_LINK_CLASS = "text-foreground min-w-0 truncate text-sm font-medium hover:underline";

/**
 * The columns of the library's files. The name takes the free width: a
 * document links to its page, or a stored file opens or downloads, with an
 * icon by its extension. A name cut short carries its full text on hover. Then
 * the relation, the legal entity that issues it and the type, each empty where
 * the document has none; when it last changed and who changed it; and the
 * row's menu. The language, the file size and the copies sent by mail live on
 * the document's page, so the names keep their room.
 */
export function useDocumentColumns() {
  const t = useTranslations("documents");
  const tTemplates = useTranslations("documentTemplates");
  const { formatDateTime } = useDateFormat();
  const modifiedText = useModifiedText();
  const downloadFile = useDownloadDocumentFile();

  return useMemo<ColumnDef<DocumentListItem, unknown>[]>(
    () => [
      {
        id: "title",
        header: t("columns.title"),
        // A link, so the keyboard reaches the page; the row's click is for the mouse.
        cell: documentCell((document) =>
          isFileDocument(document) ? (
            <FileDocumentName document={document} onDownload={downloadFile} />
          ) : (
            <div className={NAME_CELL_CLASS}>
              <FileText className="text-muted-foreground size-4 shrink-0" aria-hidden="true" />
              <Link
                href={`/documents/${document.id}`}
                onClick={(event) => event.stopPropagation()}
                className={NAME_LINK_CLASS}
                title={document.title}
              >
                {document.title}
              </Link>
            </div>
          )
        ),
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
          const updatedAt = row.original.updatedAt;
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
          <ModifiedBy user={row.original.updatedBy} unknownLabel={t("modified.unknownEditor")} />
        ),
      },
      {
        id: "actions",
        header: () => <span className="sr-only">{t("columns.actions")}</span>,
        size: 52,
        cell: ({ row }) => <DocumentRowActions document={row.original} />,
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
