"use client";

import { useCallback, useMemo, useState, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { ArrowLeft, ExternalLink, Info, Pencil, Plus, Trash2 } from "lucide-react";
import type { ColumnDef, SortingState } from "@tanstack/react-table";
import { SenseySearchInput } from "@oba/shared/components/sensey-search-input";
import { SenseyTable } from "@oba/shared/components/sensey-table";
import { SelectFieldStandalone, type SelectOption } from "@oba/shared/features/form";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { InlineAlert } from "@/components/ui/inline-alert";
import { PageHeader } from "@/components/ui/page-header";
import { isOrganizationAdmin } from "@/features/updates/lib/organization-admin";
import { cn } from "@/lib/utils";
import { useDeleteEvidence, useEvidenceFilterParams, useEvidenceList } from "../hooks/use-evidence";
import { toEvidenceListParams } from "../hooks/register-filter-params";
import { controlSearchHref } from "../hooks/use-requirement-columns";
import { COMPLIANCE_ROUTES } from "../lib/compliance-routes";
import {
  EVIDENCE_TYPES,
  EvidenceSortBySchema,
  EvidenceType,
  EvidenceTypeSchema,
  todayDateOnly,
  type Evidence,
} from "../schemas";
import { RegisterDeleteDialog } from "./register-delete-dialog";
import { RegisterLoadError } from "./register-load-error";
import { EvidenceDialog } from "./evidence-dialog";

const NO_VALUE = "–";

/** Where an evidence item's proof lives: a pull request, a ticket, a backup run or its files. */
function EvidenceSource({ evidence }: { evidence: Evidence }) {
  const t = useTranslations("compliance.evidence");
  const linkClass =
    "text-primary inline-flex items-center gap-1 text-xs underline-offset-2 hover:underline";

  switch (evidence.type) {
    case EvidenceType.PULL_REQUEST:
      if (!evidence.pullRequest) return <span className="text-muted-foreground">{NO_VALUE}</span>;
      return evidence.pullRequest.url ? (
        <a href={evidence.pullRequest.url} target="_blank" rel="noreferrer" className={linkClass}>
          <span className="truncate">{evidence.pullRequest.title}</span>
          <ExternalLink className="size-3 shrink-0" aria-hidden />
        </a>
      ) : (
        <span className="text-xs">{evidence.pullRequest.title}</span>
      );
    case EvidenceType.TICKET:
      if (!evidence.ticket) return <span className="text-muted-foreground">{NO_VALUE}</span>;
      return (
        <Link
          href={`/ticket/${encodeURIComponent(evidence.ticket.key)}`}
          className={linkClass}
          title={evidence.ticket.title}
        >
          <span className="font-mono">{evidence.ticket.key}</span>
        </Link>
      );
    case EvidenceType.BACKUP_RUN:
      return (
        <Link href="/backup-runs" className={linkClass}>
          {t("source.backupRun")}
        </Link>
      );
    case EvidenceType.FILE:
      return <span className="text-xs">{t("source.files")}</span>;
  }
}

interface EvidenceColumnsOptions {
  canManage: boolean;
  today: string;
  onEdit: (evidence: Evidence) => void;
  onDelete: (evidence: Evidence) => void;
}

/** Columns of the evidence table; a sortable column's id is the server's `sortBy` value. */
function useEvidenceColumns({ canManage, today, onEdit, onDelete }: EvidenceColumnsOptions) {
  const t = useTranslations("compliance.evidence");

  return useMemo<ColumnDef<Evidence, unknown>[]>(() => {
    const columns: ColumnDef<Evidence, unknown>[] = [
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
        id: "type",
        accessorKey: "type",
        header: t("columns.type"),
        size: 130,
        cell: ({ row }) => (
          <span className="kazan-grid-chip">{t(`types.${row.original.type}`)}</span>
        ),
      },
      {
        id: "source",
        header: t("columns.source"),
        size: 180,
        enableSorting: false,
        cell: ({ row }) => <EvidenceSource evidence={row.original} />,
      },
      {
        id: "collectedAt",
        accessorKey: "collectedAt",
        header: t("columns.collectedAt"),
        size: 120,
        cell: ({ row }) => (
          <span className="font-mono text-xs tabular-nums">{row.original.collectedAt}</span>
        ),
      },
      {
        id: "validUntil",
        accessorKey: "validUntil",
        header: t("columns.validUntil"),
        size: 120,
        cell: ({ row }) => {
          const validUntil = row.original.validUntil;
          if (!validUntil) return <span className="text-muted-foreground">{NO_VALUE}</span>;
          const expired = validUntil < today;
          return (
            <span
              className={cn(
                "font-mono text-xs tabular-nums",
                expired && "text-red-700 dark:text-red-400"
              )}
              title={expired ? t("expired") : undefined}
            >
              {validUntil}
            </span>
          );
        },
      },
      {
        id: "controls",
        header: t("columns.controls"),
        size: 160,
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
              onClick={() => onEdit(row.original)}
            >
              <Pencil className="size-4" aria-hidden />
            </Button>
            <Button
              variant="ghost"
              size="icon"
              aria-label={t("deleteTitle", { key: row.original.key })}
              onClick={() => onDelete(row.original)}
            >
              <Trash2 className="size-4" aria-hidden />
            </Button>
          </div>
        ),
      });
    }
    return columns;
  }, [t, canManage, today, onEdit, onDelete]);
}

/**
 * The evidence register: proof that the controls work, each item with its
 * source (a pull request, a ticket, a backup run or files), when it was
 * collected, how long it is valid and the controls it supports. Search, the
 * type filter and the sort live in the URL and run on the server. Members
 * read; organization admins add, edit and delete.
 */
export function EvidenceRegister() {
  const t = useTranslations("compliance.evidence");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);
  const today = todayDateOnly();

  const [filters, setFilters] = useEvidenceFilterParams();
  const params = useMemo(() => toEvidenceListParams(filters), [filters]);
  const isNarrowed = Boolean(params.search || params.type);
  const query = useEvidenceList(params);
  const evidence = useMemo((): Evidence[] => query.data?.data ?? [], [query.data?.data]);

  const [isDialogOpen, setIsDialogOpen] = useState(false);
  const [editing, setEditing] = useState<Evidence | undefined>(undefined);
  const [deleting, setDeleting] = useState<Evidence | undefined>(undefined);
  const deleteEvidence = useDeleteEvidence();

  const handleAdd = useCallback(() => {
    setEditing(undefined);
    setIsDialogOpen(true);
  }, []);
  const handleEdit = useCallback((item: Evidence) => {
    setEditing(item);
    setIsDialogOpen(true);
  }, []);
  const handleDelete = useCallback((item: Evidence) => setDeleting(item), []);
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

  const typeOptions = useMemo(
    (): SelectOption[] => EVIDENCE_TYPES.map((value) => ({ value, label: t(`types.${value}`) })),
    [t]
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
    <div className="mx-auto flex w-full max-w-6xl flex-col gap-6 px-4 py-6 sm:px-6 sm:py-8">
      <Button variant="ghost" size="sm" className="-ml-2 gap-1.5 self-start" asChild>
        <Link href={COMPLIANCE_ROUTES.field}>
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
        <div className="w-full sm:w-48">
          <SelectFieldStandalone
            value={filters.type ?? ""}
            onValueChange={(value) => {
              const parsed = EvidenceTypeSchema.safeParse(value);
              void setFilters({ type: parsed.success ? parsed.data : null });
            }}
            options={typeOptions}
            placeholder={t("filter.typeAll")}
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
        <RegisterLoadError
          error={query.error}
          isRetrying={query.isFetching}
          onRetry={() => void query.refetch()}
        />
      ) : (
        <SenseyTable<Evidence>
          columns={columns}
          data={evidence}
          sorting={sorting}
          onSortingChange={handleSortingChange}
          isLoading={query.isPending}
          emptyMessage={emptyMessage}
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
