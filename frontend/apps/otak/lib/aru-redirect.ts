import { stripLocale } from "@oba/shared/libs/i18n/locale-prefix";

/**
 * Otak paths whose screens now live in Aru, under the same path. Bookmarks
 * and links sent before the move still reach the page they named.
 */
const MOVED_TO_ARU = /^\/(documents|templates)(\/|$)/;

/**
 * The Aru URL an old Otak address moved to, or null when Otak still serves it.
 * Path, locale prefix and query are kept as they are, so Aru's own locale
 * handling sees the same address Otak did.
 */
export function movedToAruUrl(url: URL, aruOrigin: string): string | null {
  if (!MOVED_TO_ARU.test(stripLocale(url.pathname))) return null;
  return `${aruOrigin}${url.pathname}${url.search}`;
}
