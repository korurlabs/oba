"use client";

import { useCallback, useMemo, useState } from "react";
import { useTranslations } from "next-intl";
import { BookOpen, Plus, X } from "lucide-react";
import { SenseySearchInput } from "@oba/shared/components/sensey-search-input";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { useRouter } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { PageHeader } from "@/components/ui/page-header";
import { ComplianceLoadError } from "@/features/compliance/components/compliance-load-error";
import { useRunbooks } from "../hooks/use-runbooks";
import { toRunbookListParams, useRunbookFilterParams } from "../hooks/use-runbook-filter-params";
import { canWriteRunbooks } from "../lib/runbook-access";
import { runbookDetailHref } from "../lib/runbook-routes";
import { RunbookSortBySchema, type RunbookListItem } from "../schemas";
import { RunbookDialog } from "./runbook-dialog";
import { RunbookTable } from "./runbook-table";

/**
 * The organization's runbooks, by key unless the reader sorts otherwise.
 * Search and sort live in the URL, so a reload or a shared link opens the
 * same list. Every member reads them; only an OWNER or ADMIN of the default
 * organization gets the control that writes a new one, which the server
 * enforces as well. A new runbook opens on its own page.
 */
export function RunbookList() {
  const t = useTranslations("runbooks");
  const tErrors = useTranslations("errors");
  const router = useRouter();
  const { data: meResponse } = useGetMe();
  const canWrite = canWriteRunbooks(meResponse?.data);

  const [filters, setFilters] = useRunbookFilterParams();
  // Query keys hash by value, so a new object with the same values reads the same list.
  const params = toRunbookListParams(filters);
  const isNarrowed = Boolean(filters.search || filters.key);

  const { data: response, isPending, isError, isFetching, refetch } = useRunbooks(params);
  const runbooks = useMemo((): RunbookListItem[] => response?.data ?? [], [response?.data]);

  const [isDialogOpen, setIsDialogOpen] = useState(false);

  const handleSearchChange = (value: string | undefined) => {
    void setFilters({ search: value ?? null });
  };
  const handleSortChange = useCallback(
    (sortBy: string | null, sortDirection: "asc" | "desc" | null) => {
      const parsed = RunbookSortBySchema.safeParse(sortBy);
      void setFilters({ sortBy: parsed.success ? parsed.data : null, sortDirection });
    },
    [setFilters]
  );
  // Bumped to empty the search box at once; its typed text is held inside it
  // until the debounce runs, so a cleared URL value alone would not reset it.
  const [searchResetSignal, setSearchResetSignal] = useState(0);
  const handleClearFilters = () => {
    setSearchResetSignal((current) => current + 1);
    void setFilters({ search: null, key: null });
  };

  const emptyMessage = (
    <div className="border-border flex flex-col items-center gap-2 border border-dashed px-4 py-12 text-center">
      <span
        aria-hidden
        className="border-primary/40 text-primary mb-2 flex size-12 items-center justify-center border border-dashed"
      >
        <BookOpen className="size-6" />
      </span>
      <span className="text-foreground text-sm font-semibold">
        {isNarrowed ? t("emptyFiltered") : t("emptyTitle")}
      </span>
      {isNarrowed ? (
        <Button variant="outline" size="sm" className="mt-2" onClick={handleClearFilters}>
          {t("filter.clear")}
        </Button>
      ) : (
        <span className="text-muted-foreground text-sm">
          {canWrite ? t("emptyDescription") : t("emptyDescriptionReader")}
        </span>
      )}
    </div>
  );

  return (
    <div className="mx-auto flex w-full max-w-6xl flex-col gap-6 px-4 py-6 sm:px-6 sm:py-8">
      <PageHeader title={t("title")} description={t("description")}>
        {/* Its own row under the heading, search first as on the other lists. */}
        <div className="flex w-full flex-wrap items-center gap-2">
          <SenseySearchInput
            value={filters.search}
            onSearchChange={handleSearchChange}
            placeholder={t("filter.search")}
            resetSignal={searchResetSignal}
            className="w-full sm:w-56"
          />
          {/* A linked runbook opens the list narrowed to its key; the chip shows why and lifts it. */}
          {filters.key && (
            <Button
              variant="outline"
              size="sm"
              className="gap-1.5 font-mono"
              onClick={() => void setFilters({ key: null })}
              aria-label={t("filter.clearKey", { key: filters.key })}
              title={t("filter.clearKey", { key: filters.key })}
            >
              {filters.key}
              <X className="h-3.5 w-3.5" aria-hidden="true" />
            </Button>
          )}
          {canWrite && (
            <Button size="sm" className="ml-auto shrink-0" onClick={() => setIsDialogOpen(true)}>
              <Plus className="h-4 w-4" />
              {t("add")}
            </Button>
          )}
        </div>
      </PageHeader>

      {/* Also when an earlier list is still held as placeholder: showing it
          under the new search would hide that the new one failed. */}
      {isError ? (
        <ComplianceLoadError
          message={tErrors("somethingWentWrong")}
          isRetrying={isFetching}
          onRetry={() => void refetch()}
        />
      ) : (
        <RunbookTable
          runbooks={runbooks}
          isLoading={isPending}
          sortBy={filters.sortBy}
          sortDirection={filters.sortDirection}
          onSortChange={handleSortChange}
          emptyMessage={emptyMessage}
        />
      )}

      {canWrite && (
        <RunbookDialog
          open={isDialogOpen}
          onOpenChange={setIsDialogOpen}
          onSaved={(runbook) => router.push(runbookDetailHref(runbook.id))}
        />
      )}
    </div>
  );
}
