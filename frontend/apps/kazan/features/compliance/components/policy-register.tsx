"use client";

import { useCallback, useMemo, useState, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { ArrowLeft, Info, Plus } from "lucide-react";
import type { SortingState } from "@tanstack/react-table";
import { SenseySearchInput } from "@oba/shared/components/sensey-search-input";
import { SenseyTable } from "@oba/shared/components/sensey-table";
import { SelectFieldStandalone, type SelectOption } from "@oba/shared/features/form";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { InlineAlert } from "@/components/ui/inline-alert";
import { PageHeader } from "@/components/ui/page-header";
import { isOrganizationAdmin } from "@/features/updates/lib/organization-admin";
import { useDeletePolicy, usePolicies } from "../hooks/use-policies";
import { usePolicyColumns } from "../hooks/use-policy-columns";
import { usePolicyFilterParams } from "../hooks/use-policy-filter-params";
import { toPolicyListParams } from "../hooks/register-filter-params";
import { COMPLIANCE_ROUTES } from "../lib/compliance-routes";
import { PolicySortBySchema, type PolicyListResponse } from "../schemas";
import { PolicyDetailSheet } from "./policy-detail-sheet";
import { PolicyDialog } from "./policy-dialog";
import { RegisterDeleteDialog } from "./register-delete-dialog";
import { RegisterLoadError } from "./register-load-error";

/** The one value of the review filter; no choice lists every policy. */
const REVIEW_DUE = "due";

/**
 * The policy register: what the organization commits to, each policy with
 * the role that owns it and when it is next reviewed. Search, the "review
 * due" filter and the sort live in the URL and run on the server. A row opens
 * the policy's panel with its text and controls. A policy has no status: one
 * that exists is in force, one no longer in force is deleted. Members read;
 * organization admins add, edit, mark reviewed and delete.
 */
export function PolicyRegister() {
  const t = useTranslations("compliance.policies");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);

  const [filters, setFilters] = usePolicyFilterParams();
  const params = useMemo(() => toPolicyListParams(filters), [filters]);
  const query = usePolicies(params);
  const policies = useMemo((): PolicyListResponse[] => query.data?.data ?? [], [query.data?.data]);
  const isNarrowed = Boolean(params.search || params.reviewDue);
  const selectedPolicy = policies.find((policy) => policy.id === filters.selected);

  const [isDialogOpen, setIsDialogOpen] = useState(false);
  const [editing, setEditing] = useState<PolicyListResponse | undefined>(undefined);
  const [deleting, setDeleting] = useState<PolicyListResponse | undefined>(undefined);
  const deletePolicy = useDeletePolicy();

  const handleAdd = useCallback(() => {
    setEditing(undefined);
    setIsDialogOpen(true);
  }, []);
  const handleEdit = useCallback((policy: PolicyListResponse) => {
    setEditing(policy);
    setIsDialogOpen(true);
  }, []);
  const handleDelete = useCallback((policy: PolicyListResponse) => setDeleting(policy), []);
  const columns = usePolicyColumns({ canManage, onEdit: handleEdit, onDelete: handleDelete });

  const sorting = useMemo(
    (): SortingState => [{ id: filters.sortBy, desc: filters.sortDirection === "desc" }],
    [filters.sortBy, filters.sortDirection]
  );
  const handleSortingChange = useCallback(
    (next: SortingState) => {
      const parsed = PolicySortBySchema.safeParse(next[0]?.id);
      if (!next[0] || !parsed.success) {
        void setFilters({ sortBy: null, sortDirection: null });
        return;
      }
      void setFilters({ sortBy: parsed.data, sortDirection: next[0].desc ? "desc" : "asc" });
    },
    [setFilters]
  );

  const reviewOptions = useMemo(
    (): SelectOption[] => [{ value: REVIEW_DUE, label: t("filter.reviewDue") }],
    [t]
  );

  // Bumped to empty the search box at once; its typed text is held inside it
  // until the debounce runs, so a cleared URL value alone would not reset it.
  const [searchResetSignal, setSearchResetSignal] = useState(0);
  const handleClearFilters = () => {
    setSearchResetSignal((current) => current + 1);
    void setFilters({ search: null, reviewDue: null });
  };

  const emptyMessage: ReactNode = (
    <div className="flex flex-col items-center gap-2 px-4 py-12 text-center">
      <span className="text-foreground text-sm font-semibold">
        {isNarrowed ? t("emptyFiltered") : t("empty")}
      </span>
      {!isNarrowed && (
        <span className="text-muted-foreground text-sm">{t("emptyDescription")}</span>
      )}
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
        <Link href={COMPLIANCE_ROUTES.score}>
          <ArrowLeft className="h-4 w-4" aria-hidden="true" />
          {t("back")}
        </Link>
      </Button>

      <PageHeader title={t("title")} description={t("subtitle")}>
        {canManage && (
          <Button size="sm" className="gap-1.5" onClick={handleAdd}>
            <Plus className="size-4" aria-hidden />
            {t("add")}
          </Button>
        )}
      </PageHeader>

      <div className="flex w-full flex-wrap items-center gap-2">
        <SenseySearchInput
          value={filters.search}
          onSearchChange={(value) => void setFilters({ search: value ?? null })}
          placeholder={t("filter.search")}
          resetSignal={searchResetSignal}
          className="w-full sm:w-64"
        />
        <div className="w-full sm:w-44">
          <SelectFieldStandalone
            value={filters.reviewDue ? REVIEW_DUE : ""}
            onValueChange={(value) =>
              void setFilters({ reviewDue: value === REVIEW_DUE ? true : null })
            }
            options={reviewOptions}
            placeholder={t("filter.reviewAll")}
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

      {query.isError ? (
        <RegisterLoadError isRetrying={query.isFetching} onRetry={() => void query.refetch()} />
      ) : (
        <SenseyTable<PolicyListResponse>
          columns={columns}
          data={policies}
          sorting={sorting}
          onSortingChange={handleSortingChange}
          isLoading={query.isPending}
          emptyMessage={emptyMessage}
          onRowClick={(policy) => void setFilters({ selected: policy.id })}
          rowClassName="cursor-pointer"
          virtualized={false}
          enableColumnResizing={false}
          getRowId={(row) => row.id}
        />
      )}

      <PolicyDetailSheet
        policy={selectedPolicy}
        open={!!selectedPolicy}
        canManage={canManage}
        onOpenChange={(open) => {
          if (!open) void setFilters({ selected: null });
        }}
        onEdit={handleEdit}
        onDelete={handleDelete}
      />

      {canManage && (
        <>
          <PolicyDialog policy={editing} open={isDialogOpen} onOpenChange={setIsDialogOpen} />
          <RegisterDeleteDialog
            title={t("deleteTitle", { key: deleting?.key ?? "" })}
            description={t("deleteConfirm", { key: deleting?.key ?? "" })}
            open={!!deleting}
            isPending={deletePolicy.isPending}
            onOpenChange={(open) => {
              if (!open) setDeleting(undefined);
            }}
            onConfirm={() => {
              if (!deleting) return;
              deletePolicy.mutate(deleting.id, {
                onSuccess: () => {
                  if (filters.selected === deleting.id) void setFilters({ selected: null });
                  setDeleting(undefined);
                },
              });
            }}
          />
        </>
      )}
    </div>
  );
}
