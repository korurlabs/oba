"use client";

import { useCallback, useMemo, useState, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { ArrowLeft, Info, Plus } from "lucide-react";
import type { SortingState } from "@tanstack/react-table";
import { SenseySearchInput } from "@oba/shared/components/sensey-search-input";
import { SenseyTable } from "@oba/shared/components/sensey-table";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Link, useRouter } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import { InlineAlert } from "@/components/ui/inline-alert";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { isOrganizationAdmin } from "@/features/updates/lib/organization-admin";
import { useOrganizationMembers } from "@/features/users/hooks/use-organization-members";
import { useDeletePolicy, usePolicies } from "../hooks/use-policies";
import { usePolicyColumns } from "../hooks/use-policy-columns";
import { usePolicyFilterParams } from "../hooks/use-policy-filter-params";
import { useLegacyPolicyRedirect } from "../hooks/use-legacy-selected-redirect";
import { toPolicyListParams } from "../hooks/register-filter-params";
import { COMPLIANCE_ROUTES, policyHref } from "../lib/compliance-routes";
import { ownerFilterOptions } from "../lib/risk-review";
import { PolicySortBySchema, type PolicyListResponse } from "../schemas";
import { PolicyDialog } from "./policy-dialog";
import { RegisterDeleteDialog } from "./register-delete-dialog";
import { RegisterFilterPanel, type RegisterFilterField } from "./register-filter-panel";
import { RegisterLoadError } from "./register-load-error";

/**
 * The policy register: what the organization commits to, each policy with
 * the member who owns it. Search, the owner filter and the sort live in the
 * URL and run on the server. A row leads to the policy's page with its text and controls. A
 * policy has no status: one that exists is in force, one no longer in force
 * is deleted. Members read; organization admins add, edit and delete.
 */
export function PolicyRegister() {
  const t = useTranslations("compliance.policies");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);
  const router = useRouter();
  useLegacyPolicyRedirect();

  const [filters, setFilters] = usePolicyFilterParams();
  const params = useMemo(() => toPolicyListParams(filters), [filters]);
  const query = usePolicies(params);
  const policies = useMemo((): PolicyListResponse[] => query.data?.data ?? [], [query.data?.data]);
  const isNarrowed = Boolean(params.search || params.ownerId);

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

  // The organization's members are few and not paged, so the owner filter
  // offers all of them.
  const membersQuery = useOrganizationMembers();
  const ownerOptions = useMemo(
    () => ownerFilterOptions(membersQuery.data?.data ?? []),
    [membersQuery.data?.data]
  );
  const filterFields = useMemo(
    (): RegisterFilterField[] => [
      {
        key: "owner",
        label: t("filter.owner"),
        options: ownerOptions,
        chosen: filters.owner,
        onChange: (value) => void setFilters({ owner: value }),
        search: { isLoading: membersQuery.isPending, isError: membersQuery.isError },
      },
    ],
    [t, ownerOptions, filters.owner, membersQuery.isPending, membersQuery.isError, setFilters]
  );

  // Bumped to empty the search box at once; its typed text is held inside it
  // until the debounce runs, so a cleared URL value alone would not reset it.
  const [searchResetSignal, setSearchResetSignal] = useState(0);
  const handleClearFilters = () => {
    setSearchResetSignal((current) => current + 1);
    void setFilters({ search: null, owner: null });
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
    <div className="flex w-full flex-col gap-6 px-4 py-6 sm:px-6 sm:py-8">
      <Button variant="ghost" size="sm" className="-ml-2 gap-1.5 self-start" asChild>
        <Link href={COMPLIANCE_ROUTES.score}>
          <ArrowLeft className="h-4 w-4" aria-hidden="true" />
          {t("back")}
        </Link>
      </Button>

      <PageHeading title={t("title")} description={t("subtitle")} />

      <div className="flex w-full flex-wrap items-center gap-2">
        <SenseySearchInput
          value={filters.search}
          onSearchChange={(value) => void setFilters({ search: value ?? null })}
          placeholder={t("filter.search")}
          resetSignal={searchResetSignal}
          className="w-full sm:w-64"
        />
        <div className="ml-auto flex shrink-0 items-center gap-2">
          <RegisterFilterPanel
            fields={filterFields}
            onClearAll={() => void setFilters({ owner: null })}
          />
          {canManage && (
            <Button className="shrink-0 gap-1.5" onClick={handleAdd}>
              <Plus className="size-4" aria-hidden />
              {t("add")}
            </Button>
          )}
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
          onRowClick={(policy) => router.push(policyHref(policy.key))}
          rowClassName="cursor-pointer"
          virtualized={false}
          enableColumnResizing={false}
          getRowId={(row) => row.id}
        />
      )}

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
                onSuccess: () => setDeleting(undefined),
              });
            }}
          />
        </>
      )}
    </div>
  );
}
