"use client";

import { useEffect } from "react";
import { useNow, useTranslations } from "next-intl";
import { isApiError } from "@oba/shared/api/axios";
import {
  InboxItem,
  useInboxNotifications,
  useInboxUnreadCount,
  useLogInboxFailure,
  useMarkAllInboxRead,
  useOpenNotification,
} from "@oba/shared/features/inbox";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { Button } from "@oba/ui/sky/button";
import { Card } from "@oba/ui/sky/card";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { EmptyState, LoadError } from "@oba/ui/sky/page-states";
import { TablePagination } from "@oba/ui/sky/table-pagination";
import { ToggleGroup, ToggleGroupItem } from "@oba/ui/sky/toggle-group";
import { useInboxFilterParams } from "../hooks/use-inbox-filter-params";
import { toInboxQuery } from "../lib/inbox-filters";

const PAGE_LAYOUT = "mx-auto flex max-w-3xl flex-col gap-6";
/** How often the relative times are brought up to date. */
const TIME_REFRESH_MS = 60_000;
/** Stands for a successful answer without a list, which must not look like an empty inbox. */
const NO_DATA_ERROR = new Error("The notification list answer holds no data");

function isRefusal(error: Error | null): boolean {
  return isApiError(error) && (error.status === 401 || error.status === 403);
}

/**
 * All notifications of the member in the current organization. The key starts
 * afresh on an organization switch, which cancels a pending opening of the
 * previous organization.
 */
export function InboxPage() {
  const t = useTranslations("notifications");
  const organizationId = useOrganizationId();

  if (!organizationId) {
    return (
      <div className={PAGE_LAYOUT}>
        <PageHeading title={t("title")} description={t("subtitle")} />
        <EmptyState
          title={t("noOrganization.title")}
          description={t("noOrganization.description")}
        />
      </div>
    );
  }
  return <InboxList key={organizationId} organizationId={organizationId} />;
}

function InboxList({ organizationId }: { organizationId: string }) {
  const t = useTranslations("notifications");
  const tInbox = useTranslations("inbox");
  const tErrors = useTranslations("errors");
  const now = useNow({ updateInterval: TIME_REFRESH_MS });
  const [filters, setFilters] = useInboxFilterParams();
  const query = toInboxQuery(filters);
  const { data, error, isPending, isSuccess, isFetching, refetch } = useInboxNotifications(
    organizationId,
    query
  );
  const failure = error ?? (isSuccess && !data.data ? NO_DATA_ERROR : null);
  useLogInboxFailure("[InboxPage] loading the notifications failed:", failure, isSuccess);
  // The bell in the shell reads the same query, and logs its failure.
  const {
    data: count,
    error: countError,
    refetch: refetchCount,
  } = useInboxUnreadCount(organizationId);
  // Above the state switch: unmounting this hook would cancel an opening.
  const { open, markRead } = useOpenNotification(organizationId);
  const markAllRead = useMarkAllInboxRead();

  // A member who lost access must not keep reading the cached rows. The list is not polled,
  // so the polled count is what notices it while the page stays open.
  const isRefused = isRefusal(error) || isRefusal(countError);
  const shownFailure = failure ?? (isRefused ? countError : null);
  const rows = (!isRefused && data?.data) || [];
  const pagination = isRefused ? undefined : data?.pagination;
  const totalPages = pagination?.totalPages ?? 0;
  const canMarkAll =
    !isRefused && ((count?.unreadCount ?? 0) > 0 || rows.some((row) => !row.readAt));
  const isMarkAllDisabled = !canMarkAll || markAllRead.isPending;

  // The list can be shorter than the page in the URL, such as after an organization switch.
  const page = query.page ?? 1;
  const isPastEnd = totalPages > 0 && page > totalPages;
  useEffect(() => {
    if (isPastEnd) void setFilters({ page: totalPages });
  }, [isPastEnd, totalPages, setFilters]);

  const isLoading = !shownFailure && (isPending || isPastEnd);
  const hasRows = rows.length > 0 && !isPastEnd;
  const emptyText = filters.unread ? "emptyUnread" : "empty";

  return (
    <div className={PAGE_LAYOUT}>
      <PageHeading
        title={t("title")}
        description={t("subtitle")}
        actions={
          // `aria-disabled` instead of `disabled`, which would drop the keyboard focus.
          <Button
            variant="outline"
            className="aria-disabled:cursor-not-allowed aria-disabled:opacity-50"
            aria-disabled={isMarkAllDisabled}
            onClick={() => {
              if (!isMarkAllDisabled) markAllRead.mutate({ organizationId });
            }}
          >
            {tInbox("markAllRead")}
          </Button>
        }
      />
      <ToggleGroup
        type="single"
        variant="outline"
        size="sm"
        value={filters.unread ? "unread" : "all"}
        onValueChange={(value: string) => {
          // Pressing the active item answers "", which must not clear the choice.
          if (value === "all" || value === "unread") {
            void setFilters({ unread: value === "unread", page: 1 });
          }
        }}
        aria-label={t("filter.label")}
      >
        <ToggleGroupItem value="all">{t("filter.all")}</ToggleGroupItem>
        <ToggleGroupItem value="unread">{t("filter.unread")}</ToggleGroupItem>
      </ToggleGroup>

      {isLoading && (
        <div className="flex flex-col gap-2" aria-busy="true">
          <span className="sr-only">{tInbox("loading")}</span>
          <div className="bg-muted h-24 animate-pulse rounded-xl" />
        </div>
      )}
      {shownFailure && (
        <LoadError
          title={tErrors("somethingWentWrong")}
          message={tErrors("unexpectedError")}
          retryLabel={tErrors("tryAgain")}
          onRetry={() => {
            if (!isFetching) void refetch();
            if (isRefusal(countError)) void refetchCount();
          }}
        />
      )}
      {!isLoading && !shownFailure && !hasRows && (
        <EmptyState title={t(`${emptyText}.title`)} description={t(`${emptyText}.description`)} />
      )}
      {hasRows && (
        <Card className="gap-0 overflow-hidden py-0">
          <ul role="list" aria-label={t("title")}>
            {rows.map((row) => (
              <InboxItem
                key={row.id}
                notification={row}
                now={now}
                onOpen={open}
                onMarkRead={markRead}
              />
            ))}
          </ul>
        </Card>
      )}
      {hasRows && pagination && totalPages > 1 && (
        <TablePagination
          page={page}
          totalPages={totalPages}
          onPageChange={(next) => void setFilters({ page: next })}
          label={t("pagination.label")}
          previousLabel={t("pagination.previous")}
          nextLabel={t("pagination.next")}
          summary={t("pagination.summary", {
            page: pagination.currentPage,
            pages: pagination.totalPages,
            total: pagination.totalElements,
          })}
        />
      )}
    </div>
  );
}
