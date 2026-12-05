"use client";

import { useCallback, useMemo, useState, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { ArrowLeft, Info, ShieldCheck } from "lucide-react";
import type { SortingState } from "@tanstack/react-table";
import { SenseySearchInput } from "@oba/shared/components/sensey-search-input";
import { SenseyTable } from "@oba/shared/components/sensey-table";
import { SelectFieldStandalone, type SelectOption } from "@oba/shared/features/form";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { EmptyState } from "@/components/ui/empty-state";
import { InlineAlert } from "@/components/ui/inline-alert";
import { PageHeader } from "@/components/ui/page-header";
import { isOrganizationAdmin } from "@/features/updates/lib/organization-admin";
import { useRequirementColumns } from "../hooks/use-requirement-columns";
import { useFramework, useRequirements } from "../hooks/use-statement-of-applicability";
import {
  APPLICABLE_FILTERS,
  toRequirementListParams,
  useSoaFilterParams,
  type ApplicableFilter,
} from "../hooks/use-soa-filter-params";
import { COMPLIANCE_ROUTES } from "../lib/compliance-routes";
import {
  ISO27001_FRAMEWORK_KEY,
  RequirementSortBySchema,
  type ComplianceRequirement,
} from "../schemas";
import { ApplicabilityDialog } from "./applicability-dialog";
import { ComplianceLoadError } from "./compliance-load-error";
import { ReadinessTile, ReadinessTileSkeleton } from "./readiness-tile";

/** The readiness tile: a skeleton, an error with retry, or the framework's readiness. */
function ReadinessSection() {
  const t = useTranslations("compliance.soa");
  const query = useFramework(ISO27001_FRAMEWORK_KEY);
  const framework = query.data?.data?.[0];

  if (query.isPending) return <ReadinessTileSkeleton />;
  if (query.isError || !query.data?.data) {
    return (
      <ComplianceLoadError
        message={t("readiness.loadError")}
        isRetrying={query.isFetching}
        onRetry={() => void query.refetch()}
      />
    );
  }
  if (!framework) {
    return (
      <div className="kazan-grid-frame bg-card py-6">
        <EmptyState
          Icon={ShieldCheck}
          title={t("readiness.missingTitle")}
          description={t("readiness.missingDescription")}
        />
      </div>
    );
  }
  return <ReadinessTile framework={framework} />;
}

/**
 * The Statement of Applicability of ISO/IEC 27001:2022: the 93 Annex A
 * controls, each with its theme, whether it applies (and why not), the
 * organization's controls linked to it and the status derived from them,
 * under a readiness tile. Search, the applicable filter and the sort live in
 * the URL and run on the server. Every member reads it; only an OWNER or
 * ADMIN gets the button that sets applicability, which the server enforces
 * as well. Linked controls are shown here and edited elsewhere.
 */
export function StatementOfApplicability() {
  const t = useTranslations("compliance.soa");
  const tErrors = useTranslations("errors");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);

  const [filters, setFilters] = useSoaFilterParams();
  const params = useMemo(() => toRequirementListParams(filters), [filters]);
  const isNarrowed = Boolean(params.search || params.applicable !== undefined);
  const { data, isPending, isError, isFetching, refetch } = useRequirements(params);
  const requirements = useMemo((): ComplianceRequirement[] => data?.data ?? [], [data?.data]);

  const [isDialogOpen, setIsDialogOpen] = useState(false);
  const [editing, setEditing] = useState<ComplianceRequirement | undefined>(undefined);
  const handleEdit = useCallback((requirement: ComplianceRequirement) => {
    setEditing(requirement);
    setIsDialogOpen(true);
  }, []);
  // Which rows are open is view state of this visit, not a filter, so it
  // stays out of the URL.
  const [expandedIds, setExpandedIds] = useState<ReadonlySet<string>>(() => new Set());
  const handleToggleExpanded = useCallback((requirementId: string) => {
    setExpandedIds((current) => {
      const next = new Set(current);
      if (next.has(requirementId)) next.delete(requirementId);
      else next.add(requirementId);
      return next;
    });
  }, []);
  const columns = useRequirementColumns({
    canManage,
    onEditApplicability: handleEdit,
    expandedIds,
    onToggleExpanded: handleToggleExpanded,
  });

  const sorting = useMemo(
    (): SortingState => [{ id: filters.sortBy, desc: filters.sortDirection === "desc" }],
    [filters.sortBy, filters.sortDirection]
  );
  const handleSortingChange = useCallback(
    (next: SortingState) => {
      const parsed = RequirementSortBySchema.safeParse(next[0]?.id);
      if (!next[0] || !parsed.success) {
        void setFilters({ sortBy: null, sortDirection: null });
        return;
      }
      void setFilters({ sortBy: parsed.data, sortDirection: next[0].desc ? "desc" : "asc" });
    },
    [setFilters]
  );

  const applicableOptions = useMemo(
    (): SelectOption[] =>
      APPLICABLE_FILTERS.map((value) => ({ value, label: t(`applicable.${value}`) })),
    [t]
  );

  // Bumped to empty the search box at once; its typed text is held inside it
  // until the debounce runs, so a cleared URL value alone would not reset it.
  const [searchResetSignal, setSearchResetSignal] = useState(0);
  const handleClearFilters = () => {
    setSearchResetSignal((current) => current + 1);
    void setFilters({ search: null, applicable: null });
  };

  const emptyMessage: ReactNode = (
    <div className="flex flex-col items-center gap-2 px-4 py-12 text-center">
      <span className="text-foreground text-sm font-semibold">
        {isNarrowed ? t("emptyFiltered") : t("empty")}
      </span>
      {isNarrowed && (
        <Button variant="outline" size="sm" className="mt-2" onClick={handleClearFilters}>
          {t("filter.clear")}
        </Button>
      )}
    </div>
  );

  return (
    <div className="mx-auto flex w-full max-w-6xl flex-col gap-6 px-4 py-6 sm:px-6 sm:py-8">
      <Button variant="ghost" size="sm" className="-ml-2 gap-1.5 self-start" asChild>
        <Link href={COMPLIANCE_ROUTES.field}>
          <ArrowLeft className="h-4 w-4" aria-hidden="true" />
          {t("back")}
        </Link>
      </Button>

      <PageHeader title={t("title")} description={t("description")} />

      <ReadinessSection />

      <div className="flex w-full flex-wrap items-center gap-2">
        <SenseySearchInput
          value={filters.search}
          onSearchChange={(value) => void setFilters({ search: value ?? null })}
          placeholder={t("filter.search")}
          resetSignal={searchResetSignal}
          className="w-full sm:w-64"
        />
        <div className="w-full sm:w-56">
          <SelectFieldStandalone
            value={filters.applicable ?? ""}
            onValueChange={(value) =>
              void setFilters({
                applicable: APPLICABLE_FILTERS.includes(value as ApplicableFilter)
                  ? (value as ApplicableFilter)
                  : null,
              })
            }
            options={applicableOptions}
            placeholder={t("filter.applicableAll")}
            clearable
          />
        </div>
      </div>

      {!canManage && (
        <InlineAlert
          variant="info"
          icon={<Info aria-hidden="true" />}
          description={t("readOnly")}
        />
      )}

      {isError ? (
        <ComplianceLoadError
          message={tErrors("somethingWentWrong")}
          isRetrying={isFetching}
          onRetry={() => void refetch()}
        />
      ) : (
        <SenseyTable<ComplianceRequirement>
          columns={columns}
          data={requirements}
          sorting={sorting}
          onSortingChange={handleSortingChange}
          isLoading={isPending}
          emptyMessage={emptyMessage}
          virtualized={false}
          enableColumnResizing={false}
          getRowId={(row) => row.id}
        />
      )}

      {canManage && (
        <ApplicabilityDialog
          requirement={editing}
          open={isDialogOpen}
          onOpenChange={setIsDialogOpen}
        />
      )}
    </div>
  );
}
