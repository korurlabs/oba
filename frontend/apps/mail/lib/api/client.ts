import { getSession } from "next-auth/react";
import { createApiClient, isApiError } from "@oba/shared/api/axios";
import { getPageUser, PAGE_USER_HEADER, USER_CHANGED } from "./page-user";

/** A page waits for what the server asks, so a slow mail server must not hold it up for long. */
const SERVER_TIMEOUT_MS = 5_000;

// The address is resolved per request from the run-time config: the API itself
// on the server, Mail's own route to it in the browser.
// Nothing is sent again by itself: a mail whose answer got lost may be on its way already.
export const api = createApiClient({
  maxRetries: 0,
  ...(typeof window === "undefined" && { timeout: SERVER_TIMEOUT_MS }),
});

// A request sent again after a new sign-in keeps the user it was made for.
api.interceptors.request.use((request) => {
  const user = getPageUser();
  if (user && !request.headers.has(PAGE_USER_HEADER)) request.headers.set(PAGE_USER_HEADER, user);
  return request;
});

api.interceptors.response.use(undefined, (error: unknown) => {
  // Announced to this tab too, so the page changes to the user who is signed in now.
  if (isApiError(error, USER_CHANGED)) void getSession();
  return Promise.reject(error);
});
