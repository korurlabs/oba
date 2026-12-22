"use client";

import { Badge } from "@oba/ui/sky/badge";
import { useMemo } from "react";
import { useLocale, useTranslations } from "next-intl";
import { Pencil, Trash2 } from "lucide-react";
import type { ColumnDef } from "@tanstack/react-table";
import { formatDateOnly } from "@oba/shared/lib/date-only";
import { Button } from "@oba/ui/sky/button";
import { cn } from "@/lib/utils";
import { ItemKeyLink, ItemTitleLink } from "../components/detail/item-link";
import { controlHref, evidenceHref } from "../lib/compliance-routes";
import { isEvidenceEditable, type EvidenceListResponse } from "../schemas";
import { NO_VALUE } from "../lib/display";
import { EvidenceSource } from "../components/evidence-source";

export interface EvidenceColumnsOptions {
  canManage: boolean;
  today: string;
  onEdit: (evidence: EvidenceListResponse) => void;
  onDelete: (evidence: EvidenceListResponse) => void;
}

/** Columns of the evidence table; a sortable column's id is the server's `sortBy` value. */
export function useEvidenceColumns({ canManage, today, onEdit, onDelete }: EvidenceColumnsOptions) {
  const t = useTranslations("compliance.evidence");
  const locale = useLocale();

  return useMemo<ColumnDef<EvidenceListResponse, unknown>[]>(() => {
    const columns: ColumnDef<EvidenceListResponse, unknown>[] = [
      {
        id: "key",
        accessorKey: "key",
        header: t("columns.key"),
        size: 90,
        cell: ({ row }) => (
          <span className="font-mono text-xs font-semibold whitespace-nowrap">
            {row.original.key}
          </span>
        ),
      },
      {
        id: "title",
        accessorKey: "title",
        header: t("columns.title"),
        meta: { flex: true },
        cell: ({ row }) => (
          <ItemTitleLink href={evidenceHref(row.original.key)}>{row.original.title}</ItemTitleLink>
        ),
      },
      {
        id: "type",
        accessorKey: "type",
        header: t("columns.type"),
        size: 130,
        cell: ({ row }) => <Badge variant="outline">{t(`types.${row.original.type}`)}</Badge>,
      },
      {
        id: "source",
        header: t("columns.source"),
        size: 180,
        enableSorting: false,
        cell: ({ row }) => <EvidenceSource evidence={row.original} />,
      },
      {
        id: "collectedAt",
        accessorKey: "collectedAt",
        header: t("columns.collectedAt"),
        size: 120,
        cell: ({ row }) => (
          <span className="text-xs tabular-nums">
            {formatDateOnly(row.original.collectedAt, locale)}
          </span>
        ),
      },
      {
        id: "validUntil",
        accessorKey: "validUntil",
        header: t("columns.validUntil"),
        size: 120,
        cell: ({ row }) => {
          const validUntil = row.original.validUntil;
          if (!validUntil) return <span className="text-muted-foreground">{NO_VALUE}</span>;
          const expired = validUntil < today;
          return (
            <span className={cn("text-xs tabular-nums", expired && "text-destructive font-medium")}>
              {formatDateOnly(validUntil, locale)}
              {expired && <span className="sr-only">{` (${t("expired")})`}</span>}
            </span>
          );
        },
      },
      {
        id: "controls",
        header: t("columns.controls"),
        size: 160,
        enableSorting: false,
        cell: ({ row }) =>
          row.original.controls.length === 0 ? (
            <span className="text-muted-foreground text-xs">{t("noControls")}</span>
          ) : (
            <ul className="flex flex-wrap gap-1">
              {row.original.controls.map((control) => (
                <li key={control.id}>
                  <ItemKeyLink href={controlHref(control.key)} title={control.name}>
                    {control.key}
                  </ItemKeyLink>
                </li>
              ))}
            </ul>
          ),
      },
    ];
    if (canManage) {
      columns.push({
        id: "actions",
        header: () => <span className="sr-only">{t("columns.actions")}</span>,
        size: 90,
        enableSorting: false,
        cell: ({ row }) => (
          <div className="flex justify-end gap-1">
            {isEvidenceEditable(row.original.type) && (
              <Button
                variant="ghost"
                size="icon"
                aria-label={t("editTitle", { key: row.original.key })}
                onClick={(event) => {
                  // The row leads to the item's page; the button only edits.
                  event.stopPropagation();
                  onEdit(row.original);
                }}
              >
                <Pencil className="size-4" aria-hidden />
              </Button>
            )}
            <Button
              variant="ghost"
              size="icon"
              aria-label={t("deleteTitle", { key: row.original.key })}
              onClick={(event) => {
                event.stopPropagation();
                onDelete(row.original);
              }}
            >
              <Trash2 className="size-4" aria-hidden />
            </Button>
          </div>
        ),
      });
    }
    return columns;
  }, [t, locale, canManage, today, onEdit, onDelete]);
}
