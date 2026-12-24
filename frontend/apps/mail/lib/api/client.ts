import { getSession } from "next-auth/react";
import type { InternalAxiosRequestConfig } from "axios";
import { ApiError, createApiClient, isApiError } from "@oba/shared/api/axios";
import { busyUntil } from "./busy";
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

type RepeatableRequest = InternalAxiosRequestConfig & { wasBusy?: boolean };

// Only reading is asked again by itself, and once. On the server the page does not wait for it:
// it is rendered without the data, and the browser asks.
api.interceptors.response.use(undefined, async (error: unknown) => {
  const until = busyUntil(error);
  const cause = error instanceof ApiError ? (error.cause as { config?: RepeatableRequest }) : null;
  const request = cause?.config;
  const isRepeated = request?.method === "get" && !request.wasBusy && typeof window !== "undefined";
  if (until === null || !request || !isRepeated) return Promise.reject(error);
  await new Promise((resolve) => setTimeout(resolve, until - Date.now()));
  return api.request({ ...request, wasBusy: true } as RepeatableRequest);
});
