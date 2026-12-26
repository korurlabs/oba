import type { DocumentListItem } from "@oba/shared/features/documents/schemas";
import { cn } from "@/lib/utils";
import { fileFamily, type FileFamily } from "../lib/document-file";
import { FileTypeIcon } from "./file-type-icon";

const TILE_CLASS: Record<FileFamily, string> = {
  text: "bg-file-text-tint text-file-text",
  pdf: "bg-file-pdf-tint text-file-pdf",
  sheet: "bg-file-sheet-tint text-file-sheet",
  other: "bg-neutral-tint text-muted-foreground",
};

/** The icon of a document on the colour of its family; decorative, as its name stands beside it. */
export function FileTypeTile({
  document,
  className,
}: {
  document: Pick<DocumentListItem, "kind" | "fileName">;
  className?: string;
}) {
  return (
    <span
      aria-hidden="true"
      className={cn(
        "grid size-6 shrink-0 place-items-center rounded-md",
        TILE_CLASS[fileFamily(document)],
        className
      )}
    >
      {/* A document written in the app has no file name and shows the text icon. */}
      <FileTypeIcon
        fileName={document.kind === "HTML" ? "document.docx" : document.fileName}
        className="size-3.5 stroke-[1.6]"
      />
    </span>
  );
}
