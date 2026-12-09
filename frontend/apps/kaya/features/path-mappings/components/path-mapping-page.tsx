"use client";

import { useTranslations } from "next-intl";
import type { ReactNode } from "react";

import { ListToolbar } from "@oba/ui/sky/list-toolbar";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { ListEmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { SearchInput } from "@oba/ui/sky/search-input";
import { useScope } from "@/features/scope/hooks/use-scope";
import { useScopeContent, type ScopeContent } from "@/features/scope/hooks/use-scope-content";
import { scopeValue } from "@/features/scope/components/scope-data";
import type { ScopeFile } from "@/features/scope/components/scope-files";
import { PackTree } from "@/features/scope/components/pack-tree";
import { describeError } from "@/lib/api/error-text";

import {
  usePathMappingFilterParams,
  type PathMappingFilterParams,
} from "../hooks/use-path-mapping-filter-params";
import { PATH_MAPPING_VERSIONS_MAX, useProviderComparison } from "../hooks/use-provider-comparison";
import type { ProviderComparisonResponse } from "../schemas";
import {
  NO_PATH_MAPPING_FILTERS,
  OnlyDifferencesToggle,
  PathMappingFilterPanel,
} from "./path-mapping-filter-panel";
import { ScopeCountNotes } from "./scope-count-notes";
import { filterComparisonRows, hasActiveFilter, shownProviders } from "./provider-comparison";
import { DeliveryLegend, ProviderComparisonTable } from "./provider-comparison-table";

/** Which versions the counts read: still loading, or the scope's versions (none for no scope). */
export type CountedVersions =
  | { status: "loading" }
  | { status: "error"; error: unknown; retry: () => void }
  | { status: "ready"; versionIds: string[] };

/**
 * The versions whose files a scope shows: every version its release or pack
 * version takes a file from. A scope that holds nothing counts no version, so
 * its counts read as unknown and the patterns still show.
 */
export function countedVersions(
  scopeLoading: boolean,
  hasScope: boolean,
  content: ScopeContent
): CountedVersions {
  if (scopeLoading) return { status: "loading" };
  if (!hasScope) return { status: "ready", versionIds: [] };
  if (content.status === "loading") return { status: "loading" };
  if (content.status === "error") {
    return { status: "error", error: content.error, retry: content.retry };
  }
  if (content.status === "empty") return { status: "ready", versionIds: [] };
  return {
    status: "ready",
    versionIds: [...new Set(content.files.map((file: ScopeFile) => file.versionId))],
  };
}

/** The ids the read sends: none above the server's limit, which then answers without counts. */
export function requestedVersionIds(versionIds: readonly string[]): string[] {
  return versionIds.length > PATH_MAPPING_VERSIONS_MAX ? [] : [...versionIds];
}

export type PathMappingBodyProps = {
  rows: readonly ProviderComparisonResponse[] | undefined;
  loading: boolean;
  error: unknown;
  onRetry: () => void;
  scope: string | null;
  /** The number of versions the scope holds, to say why counts are missing above the limit. */
  versionCount: number;
  filters: PathMappingFilterParams;
  /** Clears the search and every filter, from the empty result. */
  onClearFilters: () => void;
};

/**
 * The comparison table narrowed by the filters, or its loading, error or
 * empty state. A failed reload keeps the rows in sight with a warning.
 */
export function PathMappingBody({
  rows,
  loading,
  error,
  onRetry,
  scope,
  versionCount,
  filters,
  onClearFilters,
}: PathMappingBodyProps) {
  const t = useTranslations("pathMappings");
  const tApi = useTranslations("apiErrors");
  const tList = useTranslations("listParts");
  const failed = error !== null && error !== undefined;
  if (failed && !rows) {
    return (
      <LoadError
        title={t("page.loadFailed")}
        message={describeError(tApi, error)}
        onRetry={onRetry}
      />
    );
  }
  if (loading || !rows) return <TableLoading label={t("page.loading")} />;
  const providers = shownProviders(filters.providers);
  const shown = filterComparisonRows(rows, filters);
  return (
    <div className="flex flex-col gap-3">
      {failed && (
        <p className="text-warning-text text-sm" role="status">
          {t("page.reloadFailed", { reason: describeError(tApi, error) })}
        </p>
      )}
      <ScopeCountNotes
        scope={scope}
        versionCount={versionCount}
        chooseScope={t("notes.chooseScope")}
      />
      {shown.length === 0 ? (
        <ListEmptyState
          filtered={hasActiveFilter(filters)}
          onClearFilters={onClearFilters}
          labels={{
            emptyTitle: t("page.emptyTitle"),
            emptyDescription: t("page.emptyDescription"),
            filteredTitle: t("page.filteredTitle"),
            filteredDescription: t("page.filteredDescription"),
            clearFilters: tList("clearFilters"),
          }}
        />
      ) : (
        <>
          <ProviderComparisonTable rows={shown} providers={providers} />
          <DeliveryLegend />
        </>
      )}
    </div>
  );
}

/**
 * Every source under `.agents/` beside the pack tree, read left to right into
 * how it reaches each provider, with the number of its files in the chosen
 * scope. The search, the filters and the extra provider columns live in the URL.
 * The page only reads, so it has no draft bar.
 */
export function PathMappingPage() {
  const t = useTranslations("pathMappings.page");
  const tList = useTranslations("listParts");
  const tApi = useTranslations("apiErrors");
  const scopeState = useScope();
  const [filters, setFilters] = usePathMappingFilterParams();
  const content = useScopeContent(scopeState.scope, scopeState.owners, scopeState.release);
  const counted = countedVersions(
    scopeState.loading || scopeState.error !== null,
    scopeState.scope !== null,
    content
  );
  const versionIds = counted.status === "ready" ? counted.versionIds : [];
  const comparison = useProviderComparison(
    requestedVersionIds(versionIds),
    counted.status === "ready"
  );
  const scope = scopeState.scope === null ? null : scopeValue(scopeState.scope);
  const onChange = (change: Partial<PathMappingFilterParams>) => void setFilters(change);

  const toolbar: ReactNode = (
    <ListToolbar
      search={
        <SearchInput
          value={filters.search}
          onSearchChange={(next: string | undefined) => onChange({ search: next ?? "" })}
          label={t("search")}
          placeholder={t("searchPlaceholder")}
          clearLabel={tList("clearSearch")}
        />
      }
      actions={
        <OnlyDifferencesToggle
          filters={filters}
          onChange={onChange}
          providers={shownProviders(filters.providers)}
        />
      }
      filters={<PathMappingFilterPanel filters={filters} onChange={onChange} />}
    />
  );

  let body: ReactNode;
  if (scopeState.error !== null) {
    body = (
      <LoadError
        title={t("scopeLoadFailed")}
        message={describeError(tApi, scopeState.error)}
        onRetry={scopeState.retry}
      />
    );
  } else if (counted.status === "error") {
    body = (
      <>
        {toolbar}
        <LoadError
          title={t("filesLoadFailed")}
          message={describeError(tApi, counted.error)}
          onRetry={counted.retry}
        />
      </>
    );
  } else {
    body = (
      <>
        {toolbar}
        <PathMappingBody
          rows={comparison.data?.data ?? undefined}
          loading={counted.status === "loading" || comparison.isPending}
          error={comparison.error}
          onRetry={() => void comparison.refetch()}
          scope={scope}
          versionCount={versionIds.length}
          filters={filters}
          onClearFilters={() => onChange(NO_PATH_MAPPING_FILTERS)}
        />
      </>
    );
  }

  return (
    <div className="flex flex-col gap-6">
      <PageHeading title={t("title")} description={t("description")} />
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-[16rem_minmax(0,1fr)]">
        <aside className="lg:border-r lg:pr-4">
          {!scopeState.loading && scopeState.error === null && <PackTree state={scopeState} />}
        </aside>
        <div className="flex min-w-0 flex-col gap-6">{body}</div>
      </div>
    </div>
  );
}
