/** Names the user a page belongs to on its requests to Mail's own route; it is not sent to the API. */
export const PAGE_USER_HEADER = "X-Mail-Page-User";

/** The route's refusal of a request from the page of a user who is no longer the one signed in. */
export const USER_CHANGED = "USER_CHANGED";

let pageUser: string | null = null;

/** The API client works outside React, so the page tells it here whom it belongs to. */
export function setPageUser(userId: string | null): void {
  pageUser = userId;
}

export function getPageUser(): string | null {
  return pageUser;
}
