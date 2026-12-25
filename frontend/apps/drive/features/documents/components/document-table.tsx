"use client";

import { Fragment } from "react";
import { useLocale, useTranslations } from "next-intl";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import type { DocumentListItem } from "@oba/shared/features/documents/schemas";
import { DocumentRowActions } from "@/features/document-folders/components/document-row-actions";
import { cn } from "@/lib/utils";
import { useModifiedText } from "../hooks/use-modified-text";
import { usePeriodLabel } from "../hooks/use-period-label";
import { formatFileSize } from "../lib/document-file";
import { groupByPeriod } from "../lib/document-periods";
import { useLibraryDrag } from "./document-library-dnd";
import { FileTypeTile } from "./file-type-tile";
import { PersonName } from "./person-name";

/** The columns that make way first when the list is narrow, so the names keep their room. */
const WIDE = "hidden @2xl:table-cell";
const WIDEST = "hidden @3xl:table-cell";
const CELL = "px-1.5 py-1.5 first:pl-3.5";
const MONO = "text-muted-foreground font-mono text-[11.5px] tabular-nums";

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
  const { dayKey } = useDateFormat();
  const periodLabel = usePeriodLabel();
  const groups = groupByPeriod(
    documents,
    (document) => dayKey(document.updatedAt),
    dayKey(new Date())
  );

  return (
    <div className={cn("bg-card overflow-hidden rounded-lg border", isFetching && "opacity-60")}>
      <table
        aria-label={t("tableLabel")}
        aria-busy={isFetching}
        className="w-full table-fixed text-[13px]"
      >
        <thead className="bg-band text-muted-foreground text-left text-[12.5px]">
          <tr className="h-[34px] [&>th]:px-1.5 [&>th]:font-medium [&>th:first-child]:pl-3.5">
            <th scope="col">{t("columns.title")}</th>
            <th scope="col" className={cn(WIDE, "w-[116px]")}>
              {t("columns.updatedBy")}
            </th>
            <th scope="col" className="w-[104px]">
              {t("columns.updatedAt")}
            </th>
            <th scope="col" className={cn(WIDE, "w-[72px] text-right")}>
              {t("columns.size")}
            </th>
            <th scope="col" className={cn(WIDEST, "w-[170px]")}>
              {t("columns.relation")}
            </th>
            <th scope="col" className="w-11">
              <span className="sr-only">{t("columns.actions")}</span>
            </th>
          </tr>
        </thead>
        <tbody>
          {groups.map((group) => (
            <Fragment key={group.key}>
              <tr className="h-[29px] border-t">
                <th
                  scope="rowgroup"
                  // No column span: a span would hold open the columns a narrow list hides.
                  className="text-body px-3.5 text-left text-[12.5px] font-semibold whitespace-nowrap"
                >
                  {periodLabel(group.period)}
                </th>
              </tr>
              {group.items.map((document) => (
                <DocumentRow key={document.id} document={document} onOpen={onOpen} />
              ))}
            </Fragment>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function DocumentRow({
  document,
  onOpen,
}: {
  document: DocumentListItem;
  onOpen: (document: DocumentListItem) => void;
}) {
  const t = useTranslations("documents");
  const locale = useLocale();
  const { formatDateTime } = useDateFormat();
  const modifiedText = useModifiedText();
  const { props, isDragging } = useLibraryDrag({ kind: "document", document }, []);

  return (
    <tr
      {...props}
      // For the mouse; the keyboard has the button on the name.
      onClick={() => onOpen(document)}
      className={cn(
        "hover:bg-band border-separator relative h-[38px] cursor-pointer border-t border-dashed",
        isDragging && "opacity-50"
      )}
    >
      <td className={CELL}>
        <div className="flex items-center gap-2.5">
          <FileTypeTile document={document} />
          <button
            type="button"
            onClick={(event) => {
              event.stopPropagation();
              onOpen(document);
            }}
            className="min-w-0 cursor-pointer text-left leading-snug font-medium wrap-anywhere"
          >
            {document.title}
          </button>
        </div>
      </td>
      <td className={cn(CELL, WIDE)}>
        <PersonName user={document.updatedBy} unknownLabel={t("modified.unknownEditor")} />
      </td>
      <td className={cn(CELL, MONO)} title={formatDateTime(document.updatedAt)}>
        {modifiedText(document.updatedAt)}
      </td>
      <td className={cn(CELL, WIDE, MONO, "text-right whitespace-nowrap")}>
        {document.fileSize !== null && formatFileSize(document.fileSize, locale)}
      </td>
      <td className={cn(CELL, WIDEST, "wrap-anywhere")}>
        {document.relationName ?? (
          <span className="text-muted-foreground">
            {t(document.relationId === null ? "notLinked" : "noRelation")}
          </span>
        )}
      </td>
      <td className="py-0.5 pr-1.5">
        <DocumentRowActions document={document} />
      </td>
    </tr>
  );
}
