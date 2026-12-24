"use client";

import Link from "next/link";
import { useTranslations } from "next-intl";

import { FilterPopover } from "@oba/ui/sky/filter-popover";
import { ListToolbar } from "@oba/ui/sky/list-toolbar";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { ListEmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { SearchInput } from "@oba/ui/sky/search-input";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";
import { RelativeTime, RepositoryLink, UserLink } from "@/components/common";
import { filterLabels, ListPagination } from "@/components/common/list-parts";
import { TicketCell } from "@/features/agent-runs/components/runs-page";
import { describeError } from "@/lib/api/error-text";
import { useNow } from "@/lib/use-now";

import { usePlanFilterParams, type PlanFilterParams } from "../hooks/use-plan-filter-params";
import { usePlanFilters, usePlans } from "../hooks/use-plans";
import { PLAN_LIMITS, type PlanListResponse } from "../schemas";
import { emptyPlansText, hasActiveFilter, planUserIsAgent, toPlanQuery } from "./plan-data";
import { NO_PLAN_FILTERS, planFilterCategories } from "./plan-filters";
import { PlanPack } from "./plan-pack";
import { PlanReviewBadge } from "./plan-review-badge";

export type PlanRowsProps = {
  plans: readonly PlanListResponse[];
  now: number;
};

/** The plans as table rows, in the order the API answers: newest change first. */
export function PlanRows({ plans, now }: PlanRowsProps) {
  const t = useTranslations("plans");
  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>{t("fields.title")}</TableHead>
          <TableHead>{t("fields.kind")}</TableHead>
          <TableHead>{t("fields.repository")}</TableHead>
          <TableHead>{t("fields.pack")}</TableHead>
          <TableHead>{t("fields.user")}</TableHead>
          <TableHead>{t("fields.review")}</TableHead>
          <TableHead className="text-right">{t("fields.versions")}</TableHead>
          <TableHead className="text-right" title={t("list.openFeedbackHint")}>
            {t("fields.openFeedback")}
          </TableHead>
          <TableHead>{t("fields.updated")}</TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {plans.map((plan: PlanListResponse) => {
          return (
            <TableRow key={plan.id} className="align-top">
              <TableCell className="max-w-md font-medium break-words whitespace-normal">
                <Link href={`/plans/${encodeURIComponent(plan.id)}`} className="hover:underline">
                  {plan.title}
                </Link>
                {plan.path && (
                  <div className="text-muted-foreground font-mono text-xs break-all">
                    {plan.path}
                  </div>
                )}
                {/* An agent plan's ticket opens that ticket's agent runs. */}
                {plan.ticketKey && plan.ticketBoardId && plan.ticketId && (
                  <div>
                    <TicketCell
                      run={{
                        ticketKey: plan.ticketKey,
                        ticketId: plan.ticketId,
                        boardId: plan.ticketBoardId,
                      }}
                    />
                  </div>
                )}
              </TableCell>
              <TableCell className="whitespace-nowrap" title={t(`kindHint.${plan.kind}`)}>
                {t(`kind.${plan.kind}`)}
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <RepositoryLink repositoryId={plan.repository.id} name={plan.repository.name} />
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <PlanPack pack={plan.pack} spec={plan.kind === "SPEC"} />
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <UserLink
                  userId={plan.user.id}
                  name={plan.user.name}
                  agent={planUserIsAgent(plan)}
                />
              </TableCell>
              <TableCell>
                <PlanReviewBadge state={plan.reviewState} />
              </TableCell>
              <TableCell className="text-right tabular-nums">{plan.latestVersionNumber}</TableCell>
              <TableCell className="text-right tabular-nums">
                {/* An agent plan's feedback reaches its agent with the run a
                    decision queues, never through a session, so its count
                    only grows and would mislead. */}
                {plan.kind === "AGENT" ? (
                  <span className="text-muted-foreground" title={t("list.agentFeedbackHint")}>
                    {t("list.noCount")}
                  </span>
                ) : (
                  plan.openFeedbackCount
                )}
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <RelativeTime value={plan.lastChangedAt} now={now} />
              </TableCell>
            </TableRow>
          );
        })}
      </TableBody>
    </Table>
  );
}

/**
 * The organization's plans: specs that sessions wrote, the plans of plan mode
 * and the plans agents make for tickets, newest change first, opened on the
 * plans that wait for review.
 */
export function PlansPage() {
  const t = useTranslations("plans");
  const tList = useTranslations("listParts");
  const tApi = useTranslations("apiErrors");
  const [filters, setFilters] = usePlanFilterParams();
  const plans = usePlans(toPlanQuery(filters));
  const options = usePlanFilters();
  const now = useNow(60_000);
  const rows = plans.data?.data ?? [];
  const pagination = plans.data?.pagination ?? null;
  const optionsData = options.data?.data ?? undefined;
  const organizationHasPlans =
    optionsData === undefined ? undefined : optionsData.repositories.length > 0;

  const onChange = (change: Partial<PlanFilterParams>) => void setFilters({ ...change, page: 1 });

  return (
    <div className="flex flex-col gap-6">
      <PageHeading title={t("list.title")} description={t("list.description")} />
      <ListToolbar
        search={
          <SearchInput
            value={filters.search}
            onSearchChange={(search: string | undefined) =>
              // The API takes a search of at most this length.
              onChange({ search: search?.slice(0, PLAN_LIMITS.searchMax) ?? null })
            }
            label={t("list.searchLabel")}
            placeholder={t("list.searchPlaceholder")}
            clearLabel={tList("clearSearch")}
          />
        }
        filters={
          <FilterPopover
            categories={planFilterCategories(t, filters, onChange, optionsData)}
            onClear={() => onChange({ ...NO_PLAN_FILTERS, search: filters.search })}
            labels={filterLabels(tList)}
          />
        }
      />
      {options.error !== null && (
        <p className="text-warning-text text-sm" role="status">
          {t("list.filterOptionsFailed", { reason: describeError(tApi, options.error) })}
        </p>
      )}
      {plans.error !== null && plans.data === undefined ? (
        <LoadError
          title={t("list.loadFailed")}
          message={describeError(tApi, plans.error)}
          onRetry={() => void plans.refetch()}
        />
      ) : plans.data === undefined ? (
        <TableLoading label={t("list.loading")} />
      ) : rows.length === 0 ? (
        <ListEmptyState
          filtered={hasActiveFilter(filters) || filters.page > 1}
          onClearFilters={() => onChange(NO_PLAN_FILTERS)}
          labels={{
            emptyTitle: t(
              organizationHasPlans === false ? "list.emptyTitleNoPlans" : "list.emptyTitle"
            ),
            emptyDescription: emptyPlansText(t, filters, organizationHasPlans),
            filteredTitle: t("list.filteredTitle"),
            filteredDescription: emptyPlansText(t, filters, organizationHasPlans),
            clearFilters: tList("clearFilters"),
          }}
        />
      ) : (
        <PlanRows plans={rows} now={now} />
      )}
      <ListPagination
        pagination={pagination}
        noun={t("list.pageNoun")}
        onPageChange={(page: number) => void setFilters({ page })}
      />
    </div>
  );
}
