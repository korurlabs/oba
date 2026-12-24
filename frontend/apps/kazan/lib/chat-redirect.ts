import { stripLocale } from "@oba/shared/libs/i18n/locale-prefix";

/**
 * Kazan paths whose screens now live in Chat, under the same path. Bookmarks,
 * notifications and message links sent before the move still reach the
 * channel they named.
 */
const MOVED_TO_CHAT = /^\/chats(\/|$)/;

/**
 * The Chat URL an old Kazan address moved to, or null when Kazan still serves
 * it. Path, locale prefix and query are kept as they are, so Chat's own
 * locale handling sees the same address Kazan did.
 */
export function movedToChatUrl(url: URL, chatOrigin: string): string | null {
  if (!MOVED_TO_CHAT.test(stripLocale(url.pathname))) return null;
  return `${chatOrigin}${url.pathname}${url.search}`;
}
