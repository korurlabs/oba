import { api } from "../../../api/client";
import type { ApiResponse } from "../../../schema";
import { INBOX_ROUTES } from "../constants/api-routes";
import {
  inboxNotificationSchema,
  type InboxListFilters,
  type InboxNotification,
  type InboxUnreadCount,
} from "../schemas";

/**
 * Names the organization on the request itself, because not every app keeps
 * its organization in the session the shared client reads. An empty id is
 * refused: the client treats an empty header as absent and would silently
 * answer for the session's organization instead.
 */
function organizationConfig(organizationId: string) {
  if (organizationId === "") {
    throw new Error("An inbox request needs an organization id");
  }
  return { headers: { "X-Organization-ID": organizationId } };
}

export async function listInboxNotifications(organizationId: string, filters: InboxListFilters) {
  const res = await api.get<ApiResponse<InboxNotification[]>>(INBOX_ROUTES.list, {
    ...organizationConfig(organizationId),
    params: filters,
  });
  return res.data;
}

export async function getInboxUnreadCount(organizationId: string) {
  const res = await api.get<ApiResponse<InboxUnreadCount>>(
    INBOX_ROUTES.unreadCount,
    organizationConfig(organizationId)
  );
  return res.data;
}

/**
 * Marks one notification as read and answers the unread count after it. An id
 * that is not a GUID is refused before sending: encoding leaves `.` and `..`
 * as they are, and URL parsing would turn them into another route.
 */
export async function markInboxRead(organizationId: string, notificationId: string) {
  if (!inboxNotificationSchema.shape.id.safeParse(notificationId).success) {
    throw new Error("Marking a notification as read needs a valid id");
  }
  const res = await api.put<ApiResponse<InboxUnreadCount>>(
    INBOX_ROUTES.read(notificationId),
    undefined,
    organizationConfig(organizationId)
  );
  return res.data;
}

export async function markAllInboxRead(organizationId: string) {
  const res = await api.put<ApiResponse<InboxUnreadCount>>(
    INBOX_ROUTES.readAll,
    undefined,
    organizationConfig(organizationId)
  );
  return res.data;
}
