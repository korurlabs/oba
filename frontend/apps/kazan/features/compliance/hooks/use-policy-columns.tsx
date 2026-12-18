"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import { Pencil, Trash2 } from "lucide-react";
import type { ColumnDef } from "@tanstack/react-table";
import { Button } from "@/components/ui/button";
import { formatMemberPositions } from "@oba/shared/features/organizations/lib/member-positions";
import { ItemTitleLink } from "../components/detail/item-link";
import { policyHref } from "../lib/compliance-routes";
import { NO_VALUE } from "../lib/display";
import { reviewerName } from "../lib/risk-review";
import type { PolicyListResponse } from "../schemas";

export interface PolicyColumnsOptions {
  canManage: boolean;
  onEdit: (policy: PolicyListResponse) => void;
  onDelete: (policy: PolicyListResponse) => void;
}

/**
 * Columns of the policy register: key, title, owner and the owner's
 * positions. A sortable column's id is the server's `sortBy` value; the
 * owner has no server sort.
 */
export function usePolicyColumns({ canManage, onEdit, onDelete }: PolicyColumnsOptions) {
  const t = useTranslations("compliance.policies");
  const tPositions = useTranslations("memberPositions");

  return useMemo<ColumnDef<PolicyListResponse, unknown>[]>(() => {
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
          <ItemTitleLink href={policyHref(row.original.key)}>{row.original.title}</ItemTitleLink>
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
            {formatMemberPositions(row.original.ownerPositions, tPositions) || NO_VALUE}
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
  }, [t, tPositions, canManage, onEdit, onDelete]);
}
