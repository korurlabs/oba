"use client";

import { useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { useTranslations } from "next-intl";
import { toast } from "sonner";

import { isApiError } from "../../../api/axios";
import type { ApiResponse } from "../../../schema";
import {
  getInboxUnreadCount,
  listInboxNotifications,
  markAllInboxRead,
  markInboxRead,
} from "../api";
import type { InboxListFilters, InboxUnreadCount } from "../schemas";
import { INBOX_KEYS } from "./query-keys";

/** How often the unread count is fetched while the tab is visible. */
const INBOX_POLL_MS = 60_000;

/**
 * The unread count of one organization. The cache holds the unwrapped count.
 * An answer without data fails the query, because showing it as 0 would tell
 * the member that nothing is waiting. The caller shows the error state.
 */
export function useInboxUnreadCount(organizationId: string) {
  return useQuery({
    queryKey: INBOX_KEYS.unreadCount(organizationId),
    queryFn: async (): Promise<InboxUnreadCount> => {
      const response = await getInboxUnreadCount(organizationId);
      if (!response.data) {
        throw new Error("The unread count answer holds no data");
      }
      return response.data;
    },
    enabled: organizationId !== "",
    refetchInterval: INBOX_POLL_MS,
    refetchIntervalInBackground: false,
    // `true` would skip a focus while the count is still within its stale time,
    // so a member returning to the tab could see an outdated badge.
    refetchOnWindowFocus: "always",
  });
}

/**
 * One page of the member's notifications. The cache holds the whole answer,
 * because the caller also needs its `pagination`. The caller shows the error
 * state.
 */
export function useInboxNotifications(
  organizationId: string,
  filters: InboxListFilters,
  options?: { refetchOnMount?: "always" }
) {
  return useQuery({
    queryKey: INBOX_KEYS.list(organizationId, filters),
    queryFn: () => listInboxNotifications(organizationId, filters),
    enabled: organizationId !== "",
    refetchOnMount: options?.refetchOnMount,
  });
}

/**
 * Shows the count the server answered at once, then refreshes the inbox. An
 * answer without a count still means the server applied the change, so only
 * the direct write is skipped. The refresh is not returned: a caller that
 * awaits the mutation, such as a click that opens a notification, must not
 * wait for it.
 */
function applyMarkedRead(
  queryClient: QueryClient,
  organizationId: string,
  response: ApiResponse<InboxUnreadCount>
): void {
  if (response.data) {
    queryClient.setQueryData<InboxUnreadCount>(
      INBOX_KEYS.unreadCount(organizationId),
      response.data
    );
  }
  queryClient.invalidateQueries({ queryKey: INBOX_KEYS.all });
}

/**
 * The parts of an error that are safe to log. The error object itself is not:
 * the cause of an `ApiError` carries the request with its bearer token.
 */
function loggableError(error: Error) {
  return {
    message: error.message,
    status: isApiError(error) ? error.status : undefined,
    code: isApiError(error) ? error.code : undefined,
  };
}

/**
 * Marks one notification as read. The organization is a variable of the call:
 * a pending mutation takes over the hook's latest callbacks, so an organization
 * from the hook would receive the count of another one after a switch.
 */
export function useMarkInboxRead() {
  const queryClient = useQueryClient();
  const t = useTranslations("inbox");

  return useMutation({
    mutationFn: ({
      organizationId,
      notificationId,
    }: {
      organizationId: string;
      notificationId: string;
    }) => markInboxRead(organizationId, notificationId),
    onSuccess: (response, variables) => {
      applyMarkedRead(queryClient, variables.organizationId, response);
    },
    onError: (error: Error) => {
      console.error("[useMarkInboxRead] marking as read failed:", loggableError(error));
      toast.error(t("errors.markRead"));
    },
  });
}

/** Marks every notification of the organization given in the call as read. */
export function useMarkAllInboxRead() {
  const queryClient = useQueryClient();
  const t = useTranslations("inbox");

  return useMutation({
    mutationFn: ({ organizationId }: { organizationId: string }) =>
      markAllInboxRead(organizationId),
    onSuccess: (response, variables) => {
      applyMarkedRead(queryClient, variables.organizationId, response);
    },
    onError: (error: Error) => {
      console.error("[useMarkAllInboxRead] marking all as read failed:", loggableError(error));
      toast.error(t("errors.markAllRead"));
    },
  });
}
