"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import { Pencil, Trash2 } from "lucide-react";
import type { ColumnDef } from "@tanstack/react-table";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";
import { CiaTriple, CriticalityChip } from "../components/register-chips";
import { assetLabel } from "../lib/asset-inventory";
import { NO_VALUE } from "../lib/display";
import { AssetStatus, type AssetListResponse } from "../schemas";

export interface AssetColumnsOptions {
  canManage: boolean;
  onEdit: (asset: AssetListResponse) => void;
  onDelete: (asset: AssetListResponse) => void;
}

/** Columns of the asset table; a sortable column's id is the server's `sortBy` value. */
export function useAssetColumns({ canManage, onEdit, onDelete }: AssetColumnsOptions) {
  const t = useTranslations("compliance.assets");

  return useMemo<ColumnDef<AssetListResponse, unknown>[]>(() => {
    const columns: ColumnDef<AssetListResponse, unknown>[] = [
      {
        id: "key",
        accessorKey: "key",
        header: t("columns.key"),
        size: 90,
        cell: ({ row }) => (
          <span className="font-mono text-xs font-semibold whitespace-nowrap">
            {row.original.key ?? NO_VALUE}
          </span>
        ),
      },
      {
        id: "name",
        accessorKey: "name",
        header: t("columns.name"),
        meta: { flex: true },
        cell: ({ row }) => (
          <span className="text-foreground text-sm font-medium">{row.original.name}</span>
        ),
      },
      {
        id: "category",
        accessorKey: "category",
        header: t("columns.category"),
        size: 170,
        cell: ({ row }) => (
          <span className="text-muted-foreground text-sm">
            {t(`categories.${row.original.category}`)}
          </span>
        ),
      },
      {
        id: "source",
        accessorKey: "source",
        header: t("columns.source"),
        size: 140,
        cell: ({ row }) => (
          <span className="flex flex-col gap-0.5">
            <span className="text-muted-foreground text-sm">
              {t(`sources.${row.original.source}`)}
            </span>
            {row.original.discoveryStatus && (
              <span className="kazan-grid-chip self-start">
                {t(`discoveryStatuses.${row.original.discoveryStatus}`)}
              </span>
            )}
          </span>
        ),
      },
      {
        id: "ownerRole",
        accessorKey: "ownerRole",
        header: t("columns.owner"),
        size: 160,
        enableSorting: false,
        cell: ({ row }) => <span className="text-sm">{row.original.ownerRole ?? NO_VALUE}</span>,
      },
      {
        id: "cia",
        header: t("columns.cia"),
        size: 110,
        enableSorting: false,
        cell: ({ row }) => (
          <CiaTriple
            confidentiality={row.original.confidentiality}
            integrity={row.original.integrity}
            availability={row.original.availability}
          />
        ),
      },
      {
        id: "criticality",
        header: t("columns.criticality"),
        size: 110,
        enableSorting: false,
        cell: ({ row }) => <CriticalityChip criticality={row.original.criticality} />,
      },
      {
        id: "status",
        accessorKey: "status",
        header: t("columns.status"),
        size: 110,
        cell: ({ row }) => (
          <span
            className={cn(
              "kazan-grid-chip",
              row.original.status === AssetStatus.RETIRED && "text-muted-foreground border-dashed"
            )}
          >
            {t(`statuses.${row.original.status}`)}
          </span>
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
            <Button
              variant="ghost"
              size="icon"
              aria-label={t("editTitle", { key: assetLabel(row.original) })}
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
              aria-label={t("deleteTitle", { key: assetLabel(row.original) })}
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
