import { MailFolder, MailViewSchema, type MailView } from "@/features/mail/schemas";

export const CALENDAR_PATH = "/calendar";

/** Where the browser reaches the Oba API: a route of Mail that adds the access token on the server. */
export const OBA_API_PATH = "/api/oba";

/** The page of a folder or a shared mailbox. */
export function mailViewPath(view: MailView): string {
  return `/${view}`;
}

/** The folder or shared mailbox shown at this locale-stripped path, or null on any other page. */
export function mailViewOf(pathname: string): MailView | null {
  return MailViewSchema.safeParse(pathname.split("/")[1]).data ?? null;
}

/**
 * Opens an empty mail beside the list in view, so writing one does not lose
 * the folder; from a page without a list it opens beside the inbox.
 */
export function newMailPath(pathname: string): string {
  return `${mailViewPath(mailViewOf(pathname) ?? MailFolder.inbox)}?compose=new`;
}

/** The inbox with what was searched for on a page without a list. */
export function mailSearchPath(search: string): string {
  return `${mailViewPath(MailFolder.inbox)}?search=${encodeURIComponent(search)}`;
}

/** The sign-in route, back to `callbackUrl` afterwards. Never locale-prefixed. */
export function loginPath(callbackUrl?: string): string {
  return withCallbackUrl("/api/auth/login", callbackUrl);
}

/** The route that sends a user to onboarding, unless they have finished it by now. */
export function onboardingPath(callbackUrl?: string): string {
  return withCallbackUrl("/api/auth/onboarding", callbackUrl);
}

function withCallbackUrl(path: string, callbackUrl?: string): string {
  return callbackUrl ? `${path}?callbackUrl=${encodeURIComponent(callbackUrl)}` : path;
}
