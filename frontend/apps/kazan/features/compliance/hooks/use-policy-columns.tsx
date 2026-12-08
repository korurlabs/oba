"use client";

import { useMemo } from "react";
import { useLocale, useTranslations } from "next-intl";
import { Pencil, Trash2 } from "lucide-react";
import type { ColumnDef } from "@tanstack/react-table";
import { formatDateOnly } from "@oba/shared/lib/date-only";
import { Button } from "@/components/ui/button";
import { isPolicyReviewDue, utcTodayDateOnly } from "../lib/policy-review";
import type { PolicyListResponse } from "../schemas";

export interface PolicyColumnsOptions {
  canManage: boolean;
  onEdit: (policy: PolicyListResponse) => void;
  onDelete: (policy: PolicyListResponse) => void;
}

/**
 * Columns of the policy register: key, title, owner, review interval, last
 * review and next review, the next review marked when it is due. A sortable
 * column's id is the server's `sortBy` value; the owner has no server sort.
 */
export function usePolicyColumns({ canManage, onEdit, onDelete }: PolicyColumnsOptions) {
  const t = useTranslations("compliance.policies");
  const locale = useLocale();

  return useMemo<ColumnDef<PolicyListResponse, unknown>[]>(() => {
    const today = utcTodayDateOnly();
    const columns: ColumnDef<PolicyListResponse, unknown>[] = [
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
        id: "ownerRole",
        accessorKey: "ownerRole",
        header: t("columns.owner"),
        size: 110,
        enableSorting: false,
        cell: ({ row }) => <span className="text-sm">{row.original.ownerRole}</span>,
      },
      {
        id: "reviewIntervalMonths",
        accessorKey: "reviewIntervalMonths",
        header: t("columns.interval"),
        size: 110,
        cell: ({ row }) => (
          <span className="text-sm tabular-nums">
            {t("intervalMonths", { count: row.original.reviewIntervalMonths })}
          </span>
        ),
      },
      {
        id: "lastReviewedOn",
        accessorKey: "lastReviewedOn",
        header: t("columns.lastReviewed"),
        size: 130,
        cell: ({ row }) => (
          <span className="text-sm whitespace-nowrap">
            {formatDateOnly(row.original.lastReviewedOn, locale)}
          </span>
        ),
      },
      {
        id: "nextReviewOn",
        accessorKey: "nextReviewOn",
        header: t("columns.nextReview"),
        size: 170,
        cell: ({ row }) => (
          <span className="flex items-center gap-2 whitespace-nowrap">
            <span className="text-sm">{formatDateOnly(row.original.nextReviewOn, locale)}</span>
            {isPolicyReviewDue(row.original.nextReviewOn, today) && (
              <span className="kazan-grid-chip">{t("reviewDue")}</span>
            )}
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
  }, [t, locale, canManage, onEdit, onDelete]);
}
