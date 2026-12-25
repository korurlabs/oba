"use client";

import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import type { DocumentListItem } from "@oba/shared/features/documents/schemas";
import { PaperSheet, PaperSurface } from "@/components/paper-sheet";
import { DocumentRowActions } from "@/features/document-folders/components/document-row-actions";
import { cn } from "@/lib/utils";
import { usePeriodLabel } from "../hooks/use-period-label";
import { fileFamily } from "../lib/document-file";
import { groupByPeriod } from "../lib/document-periods";
import { useLibraryDrag } from "./document-library-dnd";
import type { DocumentListProps } from "./document-table";
import { FileTypeTile } from "./file-type-tile";

/** The files of the open folder as tiles, in the same groups as the list. */
export function DocumentGrid({ documents, isFetching, ...list }: DocumentListProps) {
  const { dayKey } = useDateFormat();
  const periodLabel = usePeriodLabel();
  const groups = groupByPeriod(
    documents,
    (document) => dayKey(document.updatedAt),
    dayKey(new Date())
  );

  return (
    <div aria-busy={isFetching} className={cn("flex flex-col gap-4", isFetching && "opacity-60")}>
      {groups.map((group) => (
        <section key={group.key}>
          <h2 className="pb-2 text-[13px]">{periodLabel(group.period)}</h2>
          <ul className="grid grid-cols-2 gap-3 @xl:grid-cols-3 @3xl:grid-cols-4 @6xl:grid-cols-5">
            {group.items.map((document) => (
              <DocumentTile key={document.id} document={document} {...list} />
            ))}
          </ul>
        </section>
      ))}
    </div>
  );
}

function DocumentTile({
  document,
  selectedId,
  onSelect,
  onOpen,
}: { document: DocumentListItem } & Omit<DocumentListProps, "documents" | "isFetching">) {
  const { formatDate, formatDateTime } = useDateFormat();
  const { props, isDragging } = useLibraryDrag({ kind: "document", document }, []);
  const selected = document.id === selectedId;
  const editor = document.updatedBy?.displayName?.trim().split(/\s+/)[0];

  return (
    <li
      {...props}
      onDoubleClick={() => onOpen(document)}
      className={cn(
        "relative flex flex-col rounded-md border",
        selected ? "bg-tint corner-marks" : "bg-card hover:border-primary",
        isDragging && "opacity-50"
      )}
    >
      <PaperSurface className="mx-1.5 mt-1.5 h-[108px] rounded-sm">
        <PaperSheet
          kind={fileFamily(document) === "sheet" ? "sheet" : "text"}
          className="top-3.5 h-28 w-[84px] gap-[5px] px-[9px] py-2.5"
        />
      </PaperSurface>
      <div className="flex flex-1 items-start gap-2 py-2.5 pr-1 pl-3">
        <FileTypeTile document={document} className="mt-0.5 size-3.5 bg-transparent" />
        <div className="flex min-w-0 flex-1 flex-col gap-[3px]">
          {/* The button covers the tile. */}
          <button
            type="button"
            aria-pressed={selected}
            onClick={() => onSelect(document)}
            className={cn(
              "cursor-pointer text-left text-[13px] leading-snug wrap-anywhere after:absolute after:inset-0 after:rounded-md",
              selected ? "font-semibold" : "font-medium"
            )}
          >
            {document.title}
          </button>
          <span
            className="text-muted-foreground text-xs"
            title={formatDateTime(document.updatedAt)}
          >
            {editor ? `${editor}, ` : ""}
            {formatDate(document.updatedAt, "monthDay")}
          </span>
        </div>
        <div className="relative z-10 -mt-1">
          <DocumentRowActions document={document} />
        </div>
      </div>
    </li>
  );
}
