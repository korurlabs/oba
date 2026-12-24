"use client";

import { useCallback, useMemo } from "react";
import { AlertTriangle } from "lucide-react";
import { useTranslations } from "next-intl";

import { FilterPopover } from "@oba/ui/sky/filter-popover";
import { ListToolbar } from "@oba/ui/sky/list-toolbar";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { ListEmptyState, LoadError } from "@oba/ui/sky/page-states";
import { SearchInput } from "@oba/ui/sky/search-input";
import { errorMessage } from "@/lib/api/error-text";
import { useIdentity } from "@/lib/identity/identity-context";
import { useNow } from "@/lib/use-now";
import { filterLabels, ListPagination } from "@/components/common/list-parts";
import { useAccountOptions } from "@/features/accounts/hooks/use-accounts";

import {
  useSessionFilterParams,
  type SessionFilterParams,
} from "../hooks/use-session-filter-params";
import {
  useSessionFilters,
  useSessions,
  useRepositories,
  WALL_PAGE_SIZE,
} from "../hooks/use-sessions";
import { SESSION_LIMITS, type SessionListResponse, type SessionQueryRequest } from "../schemas";
import { NO_SESSION_FILTERS, sessionFilterCategories, sessionsFiltered } from "./session-filters";
import { SessionTile } from "./session-tile";

const GRID = "grid grid-cols-1 gap-5 sm:grid-cols-2 xl:grid-cols-3";

/** The API's query for the filters in the URL; a filter that is not set is left out. */
export function toQuery(filters: SessionFilterParams): SessionQueryRequest {
  const query: SessionQueryRequest = { page: Math.max(1, filters.page), amount: WALL_PAGE_SIZE };
  if (filters.search !== null) query.search = filters.search;
  if (filters.repositoryId !== null) query.repositoryId = filters.repositoryId;
  if (filters.userId !== null) query.userId = filters.userId;
  if (filters.machineId !== null) query.machineId = filters.machineId;
  if (filters.model !== null) query.model = filters.model;
  if (filters.accountOrganizationUuid !== null)
    query.accountOrganizationUuid = filters.accountOrganizationUuid;
  if (filters.accountId !== null) query.accountId = filters.accountId;
  if (filters.ended !== null) query.ended = filters.ended;
  return query;
}

/**
 * The wall: one tile per session the viewer may read, newest activity first, 60
 * a page. An admin or owner reads every session of the organization; anyone
 * else reads their own and those of their agents, and the texts say so. The
 * filters live in the URL, so a filtered wall survives a reload and can be
 * shared.
 */
export function SessionWall() {
  const t = useTranslations("sessions");
  const tPlan = useTranslations("claudePlan");
  const tList = useTranslations("listParts");
  const tApi = useTranslations("apiErrors");
  const [filters, setFilters] = useSessionFilterParams();
  const query = useMemo(() => toQuery(filters), [filters]);
  const sessions = useSessions(query);
  const options = useSessionFilters();
  const repositories = useRepositories();
  const accounts = useAccountOptions();
  const readsEverySession = useIdentity().can("ADMIN");
  // Ages and the idle state move while the wall stays open.
  const now = useNow(60_000);

  const onChange = useCallback(
    (change: Partial<SessionFilterParams>) => void setFilters({ ...change, page: 1 }),
    [setFilters]
  );

  const tiles: SessionListResponse[] = sessions.data?.data ?? [];
  const pagination = sessions.data?.pagination ?? null;
  const optionErrors = [
    options.error === null
      ? null
      : t("wall.optionsFailed", { reason: errorMessage(tApi, options.error) }),
    repositories.error === null
      ? null
      : t("wall.repositoriesFailed", { reason: errorMessage(tApi, repositories.error) }),
    accounts.error === null
      ? null
      : t("wall.accountsFailed", { reason: errorMessage(tApi, accounts.error) }),
  ].filter((text): text is string => text !== null);

  const filtered = sessionsFiltered(filters);

  return (
    <div className="flex flex-col gap-6">
      <PageHeading
        title={t("wall.title")}
        description={t(readsEverySession ? "wall.description" : "wall.descriptionOwn")}
      />

      <ListToolbar
        search={
          <SearchInput
            value={filters.search}
            onSearchChange={(search: string | undefined) =>
              // The API takes a search of at most this length.
              onChange({ search: search?.slice(0, SESSION_LIMITS.searchMax) ?? null })
            }
            label={t("wall.searchLabel")}
            placeholder={t("wall.searchPlaceholder")}
            clearLabel={tList("clearSearch")}
          />
        }
        filters={
          <FilterPopover
            categories={sessionFilterCategories(
              t,
              tPlan,
              filters,
              onChange,
              options.data?.data ?? undefined,
              repositories.data?.data ?? undefined,
              readsEverySession,
              accounts.data?.data ?? undefined
            )}
            onClear={() => onChange({ ...NO_SESSION_FILTERS, search: filters.search })}
            labels={filterLabels(tList)}
          />
        }
      />

      {optionErrors.length > 0 && (
        <ul className="text-warning-text flex flex-col gap-1 text-sm" role="status">
          {optionErrors.map((text: string) => (
            <li key={text} className="flex items-start gap-2">
              <AlertTriangle className="mt-0.5 size-4 shrink-0" aria-hidden />
              <span>{text}</span>
            </li>
          ))}
        </ul>
      )}

      {sessions.error !== null && sessions.data === undefined ? (
        <LoadError
          title={t("wall.loadFailed")}
          message={errorMessage(tApi, sessions.error)}
          onRetry={() => void sessions.refetch()}
        />
      ) : sessions.data === undefined ? (
        <WallLoading />
      ) : tiles.length === 0 ? (
        <ListEmptyState
          filtered={filtered || filters.page > 1}
          onClearFilters={() => onChange(NO_SESSION_FILTERS)}
          labels={{
            emptyTitle: t("wall.emptyTitle"),
            emptyDescription: t(
              readsEverySession ? "wall.emptyDescription" : "wall.emptyDescriptionOwn"
            ),
            filteredTitle: t("wall.filteredTitle"),
            filteredDescription: t(
              readsEverySession ? "wall.filteredDescription" : "wall.filteredDescriptionOwn"
            ),
            clearFilters: tList("clearFilters"),
          }}
        />
      ) : (
        <>
          {sessions.error !== null && (
            <p className="text-warning-text flex items-start gap-2 text-sm" role="status">
              <AlertTriangle className="mt-0.5 size-4 shrink-0" aria-hidden />
              {t("wall.reloadFailed", { reason: errorMessage(tApi, sessions.error) })}
            </p>
          )}
          <div className={GRID} aria-busy={sessions.isFetching}>
            {tiles.map((session: SessionListResponse) => (
              <SessionTile key={session.id} session={session} now={now} />
            ))}
          </div>
          <ListPagination
            pagination={pagination}
            noun={t("wall.pageNoun")}
            onPageChange={(page: number) => void setFilters({ page })}
          />
        </>
      )}
    </div>
  );
}

/** The wall's outline while the first page loads. */
export function WallLoading() {
  const t = useTranslations("sessions.wall");
  return (
    <div className={GRID} aria-busy="true" aria-label={t("loading")}>
      {Array.from({ length: 6 }, (_, index: number) => (
        <div key={index} className="bg-muted h-64 animate-pulse rounded-xl border" />
      ))}
    </div>
  );
}
