import { stripLocale } from "@oba/shared/libs/i18n/locale-prefix";

/**
 * Otak paths whose screens now live in Drive, under the same path. Bookmarks
 * and links sent before the move still reach the page they named.
 */
const MOVED_TO_DRIVE = /^\/(documents|templates)(\/|$)/;

/**
 * The Drive URL an old Otak address moved to, or null when Otak still serves it.
 * Path, locale prefix and query are kept as they are, so Drive's own locale
 * handling sees the same address Otak did.
 */
export function movedToDriveUrl(url: URL, driveOrigin: string): string | null {
  if (!MOVED_TO_DRIVE.test(stripLocale(url.pathname))) return null;
  return `${driveOrigin}${url.pathname}${url.search}`;
}
