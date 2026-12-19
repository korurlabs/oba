"use client";

import { Badge } from "@oba/ui/sky/badge";
import { useMemo } from "react";
import { useTranslations } from "next-intl";
import { Eye, FileText, Pencil, Trash2 } from "lucide-react";
import type { ColumnDef } from "@tanstack/react-table";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Button } from "@/components/ui/button";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { ItemKeyLink, ItemTitleLink } from "../components/detail/item-link";
import { controlHref } from "../lib/compliance-routes";
import { ControlOutcomeChip } from "../components/control-outcome-chip";
import { ControlRequirementChips } from "../components/control-requirement-chips";
import { ControlOutcomeSelect, ControlStatusSelect } from "../components/control-row-selects";
import type { ControlListResponse, ControlOutcome, ControlStatus } from "../schemas";

/** A control row, or a category heading row that holds the controls of its category. */
export type ControlTableRow = ControlListResponse & { groupControls?: ControlListResponse[] };

interface ControlColumnsOptions {
  canManage: boolean;
  onEdit: (control: ControlListResponse) => void;
  onDelete: (control: ControlListResponse) => void;
  onOutcomeChange: (control: ControlListResponse, outcome: ControlOutcome) => void;
  onStatusChange: (control: ControlListResponse, status: ControlStatus) => void;
  /** The controls whose outcome or status is being saved; their selects wait for each answer. */
  savingControlIds: ReadonlySet<string>;
}

/**
 * The full description and expected state of a control, behind a button on its
 * row. The row shows both cut to one line so the list stays scannable; the
 * popover opens on click, Enter or Space, so the full text is reachable by
 * keyboard and on a touch screen, where a hover tooltip is not.
 */
function ControlTextPopover({ control }: { control: ControlListResponse }) {
  const t = useTranslations("compliance");
  return (
    <Popover>
      <PopoverTrigger asChild>
        <Button
          variant="ghost"
          size="icon-sm"
          aria-label={`${t("controls.showText")}: ${control.name}`}
          title={t("controls.showText")}
          className="shrink-0"
        >
          <FileText className="h-4 w-4" />
        </Button>
      </PopoverTrigger>
      <PopoverContent
        align="start"
        className="flex max-h-[min(28rem,70vh)] w-[min(36rem,90vw)] flex-col gap-4 overflow-y-auto"
      >
        <div className="flex flex-col gap-1">
          <span className="text-muted-foreground font-mono text-xs font-semibold tracking-[0.08em]">
            {control.key}
          </span>
          <p className="text-foreground text-sm font-semibold break-words">{control.name}</p>
        </div>
        {control.description && (
          <div className="flex flex-col gap-1.5">
            <span className="text-muted-foreground text-xs font-medium">
              {t("controls.fields.description")}
            </span>
            <p className="text-foreground/85 text-sm leading-relaxed break-words whitespace-pre-line">
              {control.description}
            </p>
          </div>
        )}
        <div className="flex flex-col gap-1.5">
          <span className="text-muted-foreground text-xs font-medium">
            {t("controls.fields.expected")}
          </span>
          <p className="text-foreground/85 text-sm leading-relaxed break-words whitespace-pre-line">
            {control.expected}
          </p>
        </div>
      </PopoverContent>
    </Popover>
  );
}

/**
 * Columns of the control list view. The key column leads and sorts by the
 * control's number, so KCTL-09 comes before KCTL-10. The name column takes
 * the free width and cuts the name and description to one line each, with
 * the full text one click away; every other column has a fixed width so the
 * rows line up. The requirements column shows the Annex A requirements the
 * control meets, each a link.
 * Outcome and status are selects for an organization admin and read-only
 * chips for every other reader, who may not change them. The actions column
 * holds edit and delete for an admin and a view button for every other
 * reader, who opens the control read-only.
 */
export function useControlColumns({
  canManage,
  onEdit,
  onDelete,
  onOutcomeChange,
  onStatusChange,
  savingControlIds,
}: ControlColumnsOptions) {
  const t = useTranslations("compliance");
  const dates = useDateFormat();

  return useMemo<ColumnDef<ControlTableRow, unknown>[]>(
    () => [
      {
        id: "key",
        accessorKey: "number",
        header: t("controls.columns.key"),
        size: 110,
        sortingFn: "basic",
        cell: ({ row }) => (
          <ItemKeyLink
            href={controlHref(row.original.key)}
            className="text-foreground tracking-[0.08em] whitespace-nowrap"
          >
            {row.original.key}
          </ItemKeyLink>
        ),
      },
      {
        id: "name",
        accessorKey: "name",
        header: t("controls.columns.name"),
        meta: { flex: true },
        sortingFn: "alphanumeric",
        cell: ({ row }) => (
          <div className="flex min-w-0 items-center gap-2">
            {/* The text sits out of flow, so a long name cannot widen the
                column; the column takes the table's free width instead. */}
            <div className="relative h-10 min-w-0 flex-1">
              <div className="absolute inset-0 flex min-w-0 flex-col justify-center gap-0.5">
                <ItemTitleLink href={controlHref(row.original.key)} className="truncate">
                  {row.original.name}
                </ItemTitleLink>
                <span className="text-muted-foreground truncate text-xs">
                  {row.original.description ?? row.original.expected}
                </span>
              </div>
            </div>
            <ControlTextPopover control={row.original} />
          </div>
        ),
      },
      {
        id: "category",
        accessorFn: (row) => row.category ?? "",
        header: t("controls.columns.category"),
        size: 150,
        cell: ({ row }) => (
          <span className="text-muted-foreground block truncate text-xs">
            {t(`categories.${row.original.category ?? "NONE"}`)}
          </span>
        ),
      },
      {
        id: "requirements",
        header: t("controls.columns.requirements"),
        size: 170,
        enableSorting: false,
        cell: ({ row }) => <ControlRequirementChips controlId={row.original.id} />,
      },
      {
        id: "weight",
        accessorKey: "weight",
        header: t("controls.columns.weight"),
        size: 76,
        meta: { align: "center" },
        cell: ({ row }) => (
          <Badge variant="muted" className="min-w-5 px-1 tabular-nums">
            {row.original.weight}
          </Badge>
        ),
      },
      {
        id: "outcome",
        accessorKey: "outcome",
        header: t("controls.columns.outcome"),
        size: 160,
        cell: ({ row }) =>
          canManage ? (
            <ControlOutcomeSelect
              value={row.original.outcome}
              controlName={row.original.name}
              disabled={savingControlIds.has(row.original.id)}
              onChange={(outcome) => onOutcomeChange(row.original, outcome)}
            />
          ) : (
            <ControlOutcomeChip outcome={row.original.outcome} />
          ),
      },
      {
        id: "status",
        accessorKey: "status",
        header: t("controls.columns.status"),
        size: 160,
        cell: ({ row }) =>
          canManage ? (
            <ControlStatusSelect
              value={row.original.status}
              controlName={row.original.name}
              disabled={savingControlIds.has(row.original.id)}
              onChange={(status) => onStatusChange(row.original, status)}
            />
          ) : (
            <Badge variant="outline">{t(`statuses.${row.original.status}`)}</Badge>
          ),
      },
      {
        id: "updatedAt",
        accessorKey: "updatedAt",
        header: t("controls.columns.updatedAt"),
        size: 108,
        cell: ({ row }) => (
          <span className="text-muted-foreground font-mono text-xs whitespace-nowrap tabular-nums">
            {dates.formatDate(row.original.updatedAt)}
          </span>
        ),
      },
      {
        id: "actions",
        header: () => <span className="sr-only">{t("controls.columns.actions")}</span>,
        size: canManage ? 84 : 52,
        enableSorting: false,
        cell: ({ row }) =>
          canManage ? (
            <div className="flex items-center justify-end gap-1">
              <Button
                variant="ghost"
                size="icon-sm"
                aria-label={`${t("controls.edit")}: ${row.original.name}`}
                title={t("controls.edit")}
                onClick={() => onEdit(row.original)}
              >
                <Pencil className="h-4 w-4" />
              </Button>
              <Button
                variant="ghost"
                size="icon-sm"
                aria-label={`${t("controls.delete")}: ${row.original.name}`}
                title={t("controls.delete")}
                className="text-destructive hover:text-destructive hover:[&_svg]:text-destructive"
                onClick={() => onDelete(row.original)}
              >
                <Trash2 className="h-4 w-4" />
              </Button>
            </div>
          ) : (
            <div className="flex items-center justify-end gap-1">
              <Button
                variant="ghost"
                size="icon-sm"
                aria-label={`${t("controls.view")}: ${row.original.name}`}
                title={t("controls.view")}
                onClick={() => onEdit(row.original)}
              >
                <Eye className="h-4 w-4" />
              </Button>
            </div>
          ),
      },
    ],
    [t, dates, canManage, onEdit, onDelete, onOutcomeChange, onStatusChange, savingControlIds]
  );
}
