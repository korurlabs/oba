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
import { useDeleteEvidence, useEvidenceList } from "../hooks/use-evidence";
import { useEvidenceColumns } from "../hooks/use-evidence-columns";
import { useEvidenceFilterParams } from "../hooks/use-evidence-filter-params";
import { toEvidenceListParams } from "../hooks/register-filter-params";
import { todayDateOnly } from "@oba/shared/lib/date-only";
import { COMPLIANCE_ROUTES, evidenceHref } from "../lib/compliance-routes";
import {
  EVIDENCE_TYPES,
  EvidenceSortBySchema,
  EvidenceTypeSchema,
  type EvidenceListResponse,
} from "../schemas";
import { RegisterDeleteDialog } from "./register-delete-dialog";
import { RegisterFilterPanel, type RegisterFilterField } from "./register-filter-panel";
import { RegisterLoadError } from "./register-load-error";
import { EvidenceDialog } from "./evidence-dialog";

/**
 * The evidence register: proof that the controls work, each item with its
 * source (a pull request, a ticket, a backup run or files), when it was
 * collected, how long it is valid and the controls it supports. Search, the
 * type filter and the sort live in the URL and run on the server. A row
 * leads to the item's page. Members read; organization admins add, edit and
 * delete.
 */
export function EvidenceRegister() {
  const t = useTranslations("compliance.evidence");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);
  const today = todayDateOnly();
  const router = useRouter();

  const [filters, setFilters] = useEvidenceFilterParams();
  const params = useMemo(() => toEvidenceListParams(filters), [filters]);
  const isNarrowed = Boolean(params.search || params.type);
  const query = useEvidenceList(params);
  const evidence = useMemo(
    (): EvidenceListResponse[] => query.data?.data ?? [],
    [query.data?.data]
  );

  const [isDialogOpen, setIsDialogOpen] = useState(false);
  const [editing, setEditing] = useState<EvidenceListResponse | undefined>(undefined);
  const [deleting, setDeleting] = useState<EvidenceListResponse | undefined>(undefined);
  const deleteEvidence = useDeleteEvidence();

  const handleAdd = useCallback(() => {
    setEditing(undefined);
    setIsDialogOpen(true);
  }, []);
  const handleEdit = useCallback((item: EvidenceListResponse) => {
    setEditing(item);
    setIsDialogOpen(true);
  }, []);
  const handleDelete = useCallback((item: EvidenceListResponse) => setDeleting(item), []);
  const columns = useEvidenceColumns({
    canManage,
    today,
    onEdit: handleEdit,
    onDelete: handleDelete,
  });

  const sorting = useMemo(
    (): SortingState => [{ id: filters.sortBy, desc: filters.sortDirection === "desc" }],
    [filters.sortBy, filters.sortDirection]
  );
  const handleSortingChange = useCallback(
    (next: SortingState) => {
      const parsed = EvidenceSortBySchema.safeParse(next[0]?.id);
      if (!next[0] || !parsed.success) {
        void setFilters({ sortBy: null, sortDirection: null });
        return;
      }
      void setFilters({ sortBy: parsed.data, sortDirection: next[0].desc ? "desc" : "asc" });
    },
    [setFilters]
  );

  const filterFields = useMemo(
    (): RegisterFilterField[] => [
      {
        key: "type",
        label: t("filter.type"),
        options: EVIDENCE_TYPES.map((value) => ({ value, label: t(`types.${value}`) })),
        chosen: filters.type,
        onChange: (value) => {
          const parsed = EvidenceTypeSchema.safeParse(value);
          void setFilters({ type: parsed.success ? parsed.data : null });
        },
      },
    ],
    [t, filters.type, setFilters]
  );

  // Bumped to empty the search box at once; its typed text is held inside it
  // until the debounce runs, so a cleared URL value alone would not reset it.
  const [searchResetSignal, setSearchResetSignal] = useState(0);
  const handleClearFilters = () => {
    setSearchResetSignal((current) => current + 1);
    void setFilters({ search: null, type: null });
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

      <div className="flex w-full items-center gap-2">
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
            onClearAll={() => void setFilters({ type: null })}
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
        <SenseyTable<EvidenceListResponse>
          columns={columns}
          data={evidence}
          sorting={sorting}
          onSortingChange={handleSortingChange}
          isLoading={query.isPending}
          emptyMessage={emptyMessage}
          onRowClick={(item) => router.push(evidenceHref(item.key))}
          rowClassName="cursor-pointer"
          virtualized={false}
          enableColumnResizing={false}
          getRowId={(row) => row.id}
        />
      )}

      {canManage && (
        <>
          <EvidenceDialog evidence={editing} open={isDialogOpen} onOpenChange={setIsDialogOpen} />
          <RegisterDeleteDialog
            title={t("deleteTitle", { key: deleting?.key ?? "" })}
            description={t("deleteConfirm", { key: deleting?.key ?? "" })}
            open={!!deleting}
            isPending={deleteEvidence.isPending}
            onOpenChange={(open) => {
              if (!open) setDeleting(undefined);
            }}
            onConfirm={() => {
              if (!deleting) return;
              deleteEvidence.mutate(deleting.id, { onSuccess: () => setDeleting(undefined) });
            }}
          />
        </>
      )}
    </div>
  );
}
