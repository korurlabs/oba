"use client";

import { Badge } from "@oba/ui/sky/badge";
import { useMemo } from "react";
import { useTranslations } from "next-intl";
import { Pencil, Trash2 } from "lucide-react";
import type { ColumnDef } from "@tanstack/react-table";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { formatMemberPositions } from "@oba/shared/features/organizations/lib/member-positions";
import { ItemTitleLink } from "../components/detail/item-link";
import { assetHref } from "../lib/compliance-routes";
import { DiscoveryWarningChips } from "../components/discovery-chips";
import { CiaTriple, CriticalityChip } from "../components/register-chips";
import { assetLabel } from "../lib/asset-inventory";
import { assetProviderScope } from "../lib/asset-discovery";
import { NO_VALUE } from "../lib/display";
import { reviewerName } from "../lib/risk-review";
import { AssetStatus, AssetTab, type AssetListResponse } from "../schemas";

export interface AssetColumnsOptions {
  /** The inventory, or the finds to review, which show their provider data. */
  tab: AssetTab;
  canManage: boolean;
  onEdit: (asset: AssetListResponse) => void;
  onDelete: (asset: AssetListResponse) => void;
}

/** Columns of the asset table; a sortable column's id is the server's `sortBy` value. */
export function useAssetColumns({ tab, canManage, onEdit, onDelete }: AssetColumnsOptions) {
  const t = useTranslations("compliance.assets");
  const tPositions = useTranslations("memberPositions");
  const { formatDate } = useDateFormat();

  return useMemo<ColumnDef<AssetListResponse, unknown>[]>(() => {
    if (tab === AssetTab.new) {
      // A find has no key, owner or levels before review; it is read by
      // what its provider says about it. Discovered assets are reviewed,
      // never deleted, so the finds have no row actions.
      const finds: ColumnDef<AssetListResponse, unknown>[] = [
        {
          id: "source",
          accessorKey: "source",
          header: t("columns.source"),
          size: 100,
          cell: ({ row }) => (
            <span className="text-muted-foreground text-sm">
              {t(`sources.${row.original.source}`)}
            </span>
          ),
        },
        {
          id: "resourceType",
          accessorKey: "resourceType",
          header: t("columns.resourceType"),
          size: 160,
          cell: ({ row }) => (
            <span className="text-sm">
              {row.original.resourceType
                ? t(`resourceTypes.${row.original.resourceType}`)
                : NO_VALUE}
            </span>
          ),
        },
        {
          id: "name",
          accessorKey: "name",
          header: t("columns.resourceName"),
          meta: { flex: true },
          cell: ({ row }) => (
            <ItemTitleLink
              href={assetHref(row.original.key ?? row.original.id)}
              className="break-all"
            >
              {row.original.resourceName ?? row.original.name}
            </ItemTitleLink>
          ),
        },
        {
          id: "providerScope",
          header: t("columns.providerScope"),
          size: 170,
          enableSorting: false,
          cell: ({ row }) => (
            <span className="text-muted-foreground text-sm break-all">
              {assetProviderScope(row.original) ?? NO_VALUE}
            </span>
          ),
        },
        {
          id: "region",
          header: t("columns.region"),
          size: 110,
          enableSorting: false,
          cell: ({ row }) => <span className="text-sm">{row.original.region ?? NO_VALUE}</span>,
        },
        {
          id: "firstSeenAt",
          accessorKey: "firstSeenAt",
          header: t("columns.firstSeen"),
          size: 110,
          cell: ({ row }) => (
            <span className="text-sm whitespace-nowrap">
              {row.original.firstSeenAt ? formatDate(row.original.firstSeenAt) : NO_VALUE}
            </span>
          ),
        },
        {
          id: "lastSeenAt",
          accessorKey: "lastSeenAt",
          header: t("columns.lastSeen"),
          size: 150,
          cell: ({ row }) => (
            <span className="flex flex-col gap-0.5">
              <span className="text-sm whitespace-nowrap">
                {row.original.lastSeenAt ? formatDate(row.original.lastSeenAt) : NO_VALUE}
              </span>
              <DiscoveryWarningChips asset={row.original} />
            </span>
          ),
        },
        {
          id: "discoveryStatus",
          accessorKey: "discoveryStatus",
          header: t("columns.discoveryStatus"),
          size: 110,
          cell: ({ row }) =>
            row.original.discoveryStatus ? (
              <Badge variant="outline">
                {t(`discoveryStatuses.${row.original.discoveryStatus}`)}
              </Badge>
            ) : (
              NO_VALUE
            ),
        },
        {
          id: "partOf",
          header: t("columns.partOf"),
          size: 120,
          enableSorting: false,
          cell: ({ row }) => (
            <span className="font-mono text-xs whitespace-nowrap">
              {row.original.partOf?.key ?? row.original.partOf?.name ?? NO_VALUE}
            </span>
          ),
        },
      ];
      return finds;
    }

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
          <ItemTitleLink href={assetHref(row.original.key ?? row.original.id)}>
            {row.original.name}
          </ItemTitleLink>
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
        size: 160,
        cell: ({ row }) => (
          <span className="flex flex-col gap-0.5">
            <span className="text-muted-foreground text-sm">
              {t(`sources.${row.original.source}`)}
            </span>
            <DiscoveryWarningChips asset={row.original} />
          </span>
        ),
      },
      {
        id: "owner",
        header: t("columns.owner"),
        size: 140,
        enableSorting: false,
        cell: ({ row }) => (
          <span className="text-sm">
            {row.original.owner ? reviewerName(row.original.owner) : NO_VALUE}
          </span>
        ),
      },
      {
        id: "ownerPositions",
        header: t("columns.position"),
        size: 120,
        enableSorting: false,
        cell: ({ row }) => (
          <span className="text-sm">
            {formatMemberPositions(row.original.ownerPositions, tPositions) || NO_VALUE}
          </span>
        ),
      },
      {
        id: "supplier",
        header: t("columns.supplier"),
        size: 140,
        enableSorting: false,
        cell: ({ row }) => (
          <span className="text-sm">{row.original.supplier?.name ?? NO_VALUE}</span>
        ),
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
          <Badge
            variant="outline"
            className={cn(
              row.original.status === AssetStatus.RETIRED && "text-muted-foreground border-dashed"
            )}
          >
            {t(`statuses.${row.original.status}`)}
          </Badge>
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
  }, [t, tPositions, formatDate, tab, canManage, onEdit, onDelete]);
}
