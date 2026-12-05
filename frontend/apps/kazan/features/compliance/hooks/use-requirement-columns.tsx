"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import { ChevronRight, Pencil } from "lucide-react";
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

interface RequirementTitleProps {
  requirement: ComplianceRequirement;
  isExpanded: boolean;
  onToggle: (requirementId: string) => void;
}

/**
 * The title cell: a toggle that opens the row inline to show what the
 * requirement asks and how it looks in practice. Both texts are our own
 * words; the title is ISO's short English title.
 */
export function RequirementTitle({ requirement, isExpanded, onToggle }: RequirementTitleProps) {
  const t = useTranslations("compliance.soa");
  const detailsId = `requirement-details-${requirement.id}`;
  return (
    <div className="flex min-w-0 flex-col gap-2 py-1">
      <button
        type="button"
        aria-expanded={isExpanded}
        aria-controls={detailsId}
        onClick={() => onToggle(requirement.id)}
        className="text-foreground hover:text-primary focus-visible:ring-ring flex min-w-0 items-start gap-1.5 text-left text-sm font-medium outline-none focus-visible:ring-2"
      >
        <ChevronRight
          aria-hidden
          className={cn("mt-0.5 size-4 shrink-0 transition-transform", isExpanded && "rotate-90")}
        />
        <span lang="en">{requirement.title}</span>
      </button>
      {isExpanded && (
        <dl id={detailsId} className="flex flex-col gap-2 pl-5.5">
          <div className="flex flex-col gap-0.5">
            <dt className="kazan-grid-label">{t("details.description")}</dt>
            <dd className="text-foreground/85 text-sm leading-relaxed break-words whitespace-pre-line">
              {requirement.description}
            </dd>
          </div>
          <div className="flex flex-col gap-0.5">
            <dt className="kazan-grid-label">{t("details.guidance")}</dt>
            <dd className="text-foreground/85 text-sm leading-relaxed break-words whitespace-pre-line">
              {requirement.guidance}
            </dd>
          </div>
        </dl>
      )}
    </div>
  );
}

interface RequirementColumnsOptions {
  /** True for an organization OWNER or ADMIN, the only roles the server lets set applicability. */
  canManage: boolean;
  onEditApplicability: (requirement: ComplianceRequirement) => void;
  /** The rows opened to show what the requirement asks and how it looks in practice. */
  expandedIds: ReadonlySet<string>;
  onToggleExpanded: (requirementId: string) => void;
}

/**
 * Columns of the Statement of Applicability. A sortable column's id is the
 * server's `sortBy` value: the code sorts in the standard's order
 * (`sortOrder`), so A.5.9 comes before A.5.10, and the title alphabetically.
 * The other columns have no server sort. Titles are ISO's short English
 * titles in every locale. Linked controls are shown, not edited here.
 * The title opens its row inline to show the requirement's description
 * ("What it asks") and guidance ("In practice"), so the table stays compact.
 */
export function useRequirementColumns({
  canManage,
  onEditApplicability,
  expandedIds,
  onToggleExpanded,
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
          <RequirementTitle
            requirement={row.original}
            isExpanded={expandedIds.has(row.original.id)}
            onToggle={onToggleExpanded}
          />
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
  }, [t, canManage, onEditApplicability, expandedIds, onToggleExpanded]);
}
