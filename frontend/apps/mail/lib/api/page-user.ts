import { getSession } from "next-auth/react";
import { isApiError } from "@oba/shared/api/axios";
import { api as sharedApi } from "@oba/shared/api/client";
import { setUserUpdateHeaders } from "@oba/shared/features/users/api/update-headers";

/** Names the user a page belongs to on its requests to Mail's own route; it is not sent to the API. */
export const PAGE_USER_HEADER = "X-Mail-Page-User";

/** The route's refusal of a request from the page of a user who is no longer the one signed in. */
export const USER_CHANGED = "USER_CHANGED";

let pageUser: string | null = null;

/**
 * The API client works outside React, so the page tells it here whom it belongs
 * to. The account menu saves without that client and is told as well.
 */
export function setPageUser(userId: string | null): void {
  pageUser = userId;
  setUserUpdateHeaders(userId ? { [PAGE_USER_HEADER]: userId } : {});
}

export function getPageUser(): string | null {
  return pageUser;
}

// The shared parts of the top bar, such as the notifications bell, go through Mail's route as
// well, which refuses a change that does not name the user of its page.
sharedApi.interceptors.request.use((request) => {
  if (pageUser && !request.headers.has(PAGE_USER_HEADER))
    request.headers.set(PAGE_USER_HEADER, pageUser);
  return request;
});
// Their refusal after another person signed in changes the page to that person, as Mail's own does.
sharedApi.interceptors.response.use(undefined, (error: unknown) => {
  if (isApiError(error, USER_CHANGED)) void getSession();
  return Promise.reject(error);
});
