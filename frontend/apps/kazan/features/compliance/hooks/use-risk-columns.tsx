"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import { Pencil, Trash2 } from "lucide-react";
import type { ColumnDef } from "@tanstack/react-table";
import { Button } from "@/components/ui/button";
import { RiskLevelChip } from "../components/register-chips";
import type { Risk } from "../schemas";

export interface RiskColumnsOptions {
  canManage: boolean;
  onEdit: (risk: Risk) => void;
  onDelete: (risk: Risk) => void;
}

/**
 * Columns of the risk register; a sortable column's id is the server's
 * `sortBy` value, so the level column sorts by score.
 */
export function useRiskColumns({ canManage, onEdit, onDelete }: RiskColumnsOptions) {
  const t = useTranslations("compliance.risks");

  return useMemo<ColumnDef<Risk, unknown>[]>(() => {
    const columns: ColumnDef<Risk, unknown>[] = [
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
          <span className="text-foreground text-sm font-medium">{row.original.title}</span>
        ),
      },
      {
        id: "assets",
        header: t("columns.assets"),
        size: 150,
        enableSorting: false,
        cell: ({ row }) => (
          <span
            className="text-muted-foreground font-mono text-xs"
            title={row.original.assets.map((asset) => `${asset.key} ${asset.name}`).join("\n")}
          >
            {row.original.assets.map((asset) => asset.key).join(", ")}
          </span>
        ),
      },
      {
        id: "score",
        accessorKey: "score",
        header: t("columns.level"),
        size: 130,
        cell: ({ row }) => (
          <span className="flex items-center gap-2">
            <span className="font-mono text-xs tabular-nums">{row.original.score}</span>
            <RiskLevelChip level={row.original.level} />
          </span>
        ),
      },
      {
        id: "treatment",
        accessorKey: "treatment",
        header: t("columns.treatment"),
        size: 120,
        cell: ({ row }) => (
          <span className="text-sm">{t(`treatments.${row.original.treatment}`)}</span>
        ),
      },
      {
        id: "status",
        accessorKey: "status",
        header: t("columns.status"),
        size: 130,
        cell: ({ row }) => (
          <span className="kazan-grid-chip">{t(`statuses.${row.original.status}`)}</span>
        ),
      },
      {
        id: "ownerRole",
        accessorKey: "ownerRole",
        header: t("columns.owner"),
        size: 110,
        enableSorting: false,
        cell: ({ row }) => <span className="text-sm">{row.original.ownerRole}</span>,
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
            <Button
              variant="ghost"
              size="icon"
              aria-label={t("editTitle", { key: row.original.key })}
              onClick={(event) => {
                event.stopPropagation();
                onEdit(row.original);
              }}
            >
              <Pencil className="size-4" aria-hidden />
            </Button>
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
  }, [t, canManage, onEdit, onDelete]);
}
