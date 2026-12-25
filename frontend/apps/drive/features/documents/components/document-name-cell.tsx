"use client";

import { useDownloadDocumentFile } from "@oba/shared/features/documents/hooks/use-documents";
import type { DocumentListItem } from "@oba/shared/features/documents/schemas";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { documentPageHref } from "../lib/document-file";
import { FileTypeTile } from "./file-type-tile";

const NAME_CLASS =
  "min-w-0 text-left text-[13px] leading-snug font-medium wrap-anywhere hover:underline";

/** The name of a file in the list, which opens it for the keyboard; the row's click is for the mouse. */
export function DocumentNameCell({ document }: { document: DocumentListItem }) {
  const downloadFile = useDownloadDocumentFile();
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
        <Link href={href} onClick={(event) => event.stopPropagation()} className={NAME_CLASS}>
          {document.title}
        </Link>
      )}
    </div>
  );
}
