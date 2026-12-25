import { stripLocale } from "@oba/shared/libs/i18n/locale-prefix";

/** Kazan paths whose screens now live in Chat, under the same path, so bookmarks still open them. */
const MOVED_TO_CHAT = /^\/chats(\/|$)/;

/**
 * The Chat URL an old Kazan address moved to, or null when Kazan still serves
 * it. Path, locale prefix and query are kept as they are, so Chat's own
 * locale handling sees the same address Kazan did.
 *
 * `/chats?channelId=<id>` stays in Kazan: notifications about the updates and
 * pull requests channels have that form too, and only the page behind it can
 * tell those channels from the ones in Chat.
 */
export function movedToChatUrl(url: URL, chatOrigin: string): string | null {
  const path = stripLocale(url.pathname);
  if (!MOVED_TO_CHAT.test(path)) return null;
  if (path === "/chats" && url.searchParams.has("channelId")) return null;
  return `${chatOrigin}${url.pathname}${url.search}`;
}
