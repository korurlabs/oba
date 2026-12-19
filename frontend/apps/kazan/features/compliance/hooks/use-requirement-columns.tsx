"use client";

import { Badge } from "@oba/ui/sky/badge";
import { useMemo } from "react";
import { useTranslations } from "next-intl";
import { Pencil } from "lucide-react";
import type { ColumnDef } from "@tanstack/react-table";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";
import { RequirementStatusChip } from "../components/requirement-status-chip";
import { ItemKeyLink, ItemTitleLink } from "../components/detail/item-link";
import { controlHref, requirementHref } from "../lib/compliance-routes";
import { NO_VALUE } from "../lib/display";
import { applicabilityDeciderName } from "../lib/requirement-display";
import type { RequirementListResponse } from "../schemas";

interface RequirementColumnsOptions {
  /** True for an organization OWNER or ADMIN, the only roles the server lets set applicability. */
  canManage: boolean;
  onEditApplicability: (requirement: RequirementListResponse) => void;
}

/**
 * Columns of the Statement of Applicability. A sortable column's id is the
 * server's `sortBy` value: the server sorts codes in natural order, so
 * A.5.9 comes before A.5.10, and the title alphabetically.
 * The other columns have no server sort. Titles are ISO's short English
 * titles in every locale. Linked controls are shown, not edited here.
 * The title leads to the requirement's page, which shows what it asks and
 * how it looks in practice, so the table stays compact.
 */
export function useRequirementColumns({
  canManage,
  onEditApplicability,
}: RequirementColumnsOptions) {
  const t = useTranslations("compliance.soa");

  return useMemo<ColumnDef<RequirementListResponse, unknown>[]>(() => {
    const columns: ColumnDef<RequirementListResponse, unknown>[] = [
      {
        id: "code",
        accessorKey: "code",
        header: t("columns.code"),
        size: 100,
        cell: ({ row }) => (
          <span className="text-foreground font-mono text-xs font-semibold whitespace-nowrap">
            {row.original.code}
          </span>
        ),
      },
      {
        id: "title",
        accessorKey: "title",
        header: t("columns.title"),
        meta: { flex: true },
        cell: ({ row }) => (
          <ItemTitleLink href={requirementHref(row.original.code)}>
            <span lang="en">{row.original.title}</span>
          </ItemTitleLink>
        ),
      },
      {
        id: "theme",
        accessorKey: "theme",
        header: t("columns.theme"),
        size: 140,
        enableSorting: false,
        cell: ({ row }) => (
          <span className="text-muted-foreground text-sm">
            {row.original.theme ? t(`themes.${row.original.theme}`) : NO_VALUE}
          </span>
        ),
      },
      {
        id: "applicable",
        accessorKey: "applicable",
        header: t("columns.applicable"),
        size: 240,
        enableSorting: false,
        cell: ({ row }) => {
          const requirement = row.original;
          const decidedBy = applicabilityDeciderName(requirement);
          return (
            <div className="flex min-w-0 flex-col items-start gap-1 py-1">
              <Badge
                variant="outline"
                className={cn(!requirement.applicable && "text-muted-foreground border-dashed")}
              >
                {requirement.applicable ? t("applicable.yes") : t("applicable.no")}
              </Badge>
              {requirement.justification && (
                <span className="text-muted-foreground line-clamp-2 text-xs break-words whitespace-pre-line">
                  <span className="text-foreground font-medium">
                    {requirement.applicable ? t("inclusionReason") : t("exclusionReason")}:
                  </span>{" "}
                  {requirement.justification}
                </span>
              )}
              {decidedBy && (
                <span className="text-muted-foreground text-xs">
                  {t("decidedBy", { name: decidedBy })}
                </span>
              )}
            </div>
          );
        },
      },
      {
        id: "controls",
        accessorFn: (row) => row.controls.length,
        header: t("columns.controls"),
        size: 180,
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
      {
        id: "status",
        accessorKey: "status",
        header: t("columns.status"),
        size: 140,
        enableSorting: false,
        cell: ({ row }) => <RequirementStatusChip status={row.original.status} />,
      },
    ];

    if (canManage) {
      columns.push({
        id: "actions",
        header: () => <span className="sr-only">{t("columns.actions")}</span>,
        size: 60,
        enableSorting: false,
        cell: ({ row }) => (
          <Button
            type="button"
            variant="ghost"
            size="icon"
            className="size-8"
            aria-label={t("editApplicability", { code: row.original.code })}
            title={t("editApplicability", { code: row.original.code })}
            onClick={(event) => {
              // The row leads to the requirement's page; the button only edits.
              event.stopPropagation();
              onEditApplicability(row.original);
            }}
          >
            <Pencil aria-hidden className="size-4" />
          </Button>
        ),
      });
    }
    return columns;
  }, [t, canManage, onEditApplicability]);
}
