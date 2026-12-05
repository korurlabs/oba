"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import { Pencil } from "lucide-react";
import type { ColumnDef } from "@tanstack/react-table";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";
import { RequirementStatusChip } from "../components/requirement-status-chip";
import type { ComplianceRequirement } from "../schemas";

/** The control list narrowed to one control by its key, which a linked control opens. */
export function controlSearchHref(controlKey: string): string {
  return `/compliance/controls?search=${encodeURIComponent(controlKey)}`;
}

/** Shown for a missing value, such as the theme of a framework without themes. */
const NO_VALUE = "–";

/**
 * The name of whoever last set the requirement's applicability, or null
 * without a decision or once that user is deleted.
 */
export function applicabilityDeciderName(requirement: ComplianceRequirement): string | null {
  const name = [
    requirement.applicabilityUpdatedByFirstName,
    requirement.applicabilityUpdatedByLastName,
  ]
    .filter((part): part is string => !!part && part.trim() !== "")
    .join(" ")
    .trim();
  return name === "" ? null : name;
}

interface RequirementColumnsOptions {
  /** True for an organization OWNER or ADMIN, the only roles the server lets set applicability. */
  canManage: boolean;
  onEditApplicability: (requirement: ComplianceRequirement) => void;
}

/**
 * Columns of the Statement of Applicability. A sortable column's id is the
 * server's `sortBy` value: the code sorts in the standard's order
 * (`sortOrder`), so A.5.9 comes before A.5.10, and the title alphabetically.
 * The other columns have no server sort. Titles are ISO's short English
 * titles in every locale. Linked controls are shown, not edited here.
 */
export function useRequirementColumns({
  canManage,
  onEditApplicability,
}: RequirementColumnsOptions) {
  const t = useTranslations("compliance.soa");

  return useMemo<ColumnDef<ComplianceRequirement, unknown>[]>(() => {
    const columns: ColumnDef<ComplianceRequirement, unknown>[] = [
      {
        id: "sortOrder",
        accessorKey: "sortOrder",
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
          <span lang="en" className="text-foreground text-sm font-medium">
            {row.original.title}
          </span>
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
              <span
                className={cn(
                  "kazan-grid-chip",
                  !requirement.applicable && "text-muted-foreground border-dashed"
                )}
              >
                {requirement.applicable ? t("applicable.yes") : t("applicable.no")}
              </span>
              {requirement.justification && (
                <span className="text-muted-foreground line-clamp-2 text-xs break-words whitespace-pre-line">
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
                  <Link
                    href={controlSearchHref(control.key)}
                    title={control.name}
                    className="text-primary font-mono text-xs underline-offset-2 hover:underline"
                  >
                    {control.key}
                  </Link>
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
            onClick={() => onEditApplicability(row.original)}
          >
            <Pencil aria-hidden className="size-4" />
          </Button>
        ),
      });
    }
    return columns;
  }, [t, canManage, onEditApplicability]);
}
