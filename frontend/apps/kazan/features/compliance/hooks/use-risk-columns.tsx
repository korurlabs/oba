"use client";

import { Badge } from "@oba/ui/sky/badge";
import { useMemo } from "react";
import { useLocale, useTranslations } from "next-intl";
import { formatDateOnly } from "@oba/shared/lib/date-only";
import { formatMemberPositions } from "@oba/shared/features/organizations/lib/member-positions";
import { Pencil, Trash2 } from "lucide-react";
import type { ColumnDef } from "@tanstack/react-table";
import { Button } from "@/components/ui/button";
import { ItemTitleLink } from "../components/detail/item-link";
import { riskHref } from "../lib/compliance-routes";
import { NextReviewValue, RiskLevelChip } from "../components/register-chips";
import { NO_VALUE } from "../lib/display";
import { riskRatingText } from "../lib/risk-register";
import { reviewerName } from "../lib/risk-review";
import type { RiskListResponse } from "../schemas";

export interface RiskColumnsOptions {
  canManage: boolean;
  onEdit: (risk: RiskListResponse) => void;
  onDelete: (risk: RiskListResponse) => void;
}

/**
 * Columns of the risk register, in the order of the risk treatment record:
 * key, title, category, assets, owner, the owner's position, likelihood,
 * impact, score with level, treatment, residual level, status and approval,
 * then the last and next review. A sortable column's id is the server's `sortBy` value, so the level
 * column sorts by score; category, assets, owner, position, residual level,
 * approval and last review have no server sort.
 */
export function useRiskColumns({ canManage, onEdit, onDelete }: RiskColumnsOptions) {
  const t = useTranslations("compliance.risks");
  const tPositions = useTranslations("memberPositions");
  const locale = useLocale();

  return useMemo<ColumnDef<RiskListResponse, unknown>[]>(() => {
    const columns: ColumnDef<RiskListResponse, unknown>[] = [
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
          <ItemTitleLink href={riskHref(row.original.key)}>{row.original.title}</ItemTitleLink>
        ),
      },
      {
        id: "category",
        accessorKey: "category",
        header: t("columns.category"),
        size: 120,
        enableSorting: false,
        cell: ({ row }) => <span className="text-sm">{row.original.category ?? NO_VALUE}</span>,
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
        id: "owner",
        header: t("columns.owner"),
        size: 140,
        enableSorting: false,
        cell: ({ row }) => <span className="text-sm">{reviewerName(row.original.owner)}</span>,
      },
      {
        id: "ownerPositions",
        header: t("columns.position"),
        size: 120,
        enableSorting: false,
        cell: ({ row }) => (
          <span className="text-sm">
            {formatMemberPositions(row.original.ownerPositions, tPositions)}
          </span>
        ),
      },
      {
        id: "likelihood",
        accessorKey: "likelihood",
        header: t("columns.likelihood"),
        size: 140,
        cell: ({ row }) => {
          const text = riskRatingText(t, "likelihood", row.original.likelihood);
          return (
            <span className="text-sm" title={text?.definition}>
              {text?.label ?? row.original.likelihood}
            </span>
          );
        },
      },
      {
        id: "impact",
        accessorKey: "impact",
        header: t("columns.impact"),
        size: 140,
        cell: ({ row }) => {
          const text = riskRatingText(t, "impact", row.original.impact);
          return (
            <span className="text-sm" title={text?.definition}>
              {text?.label ?? row.original.impact}
            </span>
          );
        },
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
        id: "residualLevel",
        accessorKey: "residualLevel",
        header: t("columns.residual"),
        size: 110,
        enableSorting: false,
        cell: ({ row }) =>
          row.original.residualLevel ? (
            <RiskLevelChip level={row.original.residualLevel} />
          ) : (
            <span className="text-muted-foreground text-sm">{NO_VALUE}</span>
          ),
      },
      {
        id: "status",
        accessorKey: "status",
        header: t("columns.status"),
        size: 130,
        cell: ({ row }) => <Badge variant="outline">{t(`statuses.${row.original.status}`)}</Badge>,
      },
      {
        id: "approval",
        accessorKey: "approval",
        header: t("columns.approval"),
        size: 110,
        enableSorting: false,
        cell: ({ row }) => (
          <Badge variant="outline">{t(`approvals.${row.original.approval}`)}</Badge>
        ),
      },
      {
        id: "lastReviewedOn",
        accessorKey: "lastReviewedOn",
        header: t("columns.lastReview"),
        size: 120,
        enableSorting: false,
        cell: ({ row }) => (
          <span className="text-sm whitespace-nowrap">
            {row.original.lastReviewedOn
              ? formatDateOnly(row.original.lastReviewedOn, locale)
              : NO_VALUE}
          </span>
        ),
      },
      {
        id: "nextReviewOn",
        accessorKey: "nextReviewOn",
        header: t("columns.nextReview"),
        size: 170,
        cell: ({ row }) => (
          <NextReviewValue
            overdue={row.original.reviewOverdue}
            formatted={
              row.original.nextReviewOn ? formatDateOnly(row.original.nextReviewOn, locale) : null
            }
          />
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
  }, [t, tPositions, locale, canManage, onEdit, onDelete]);
}
