import { parseAsString, parseAsStringLiteral } from "nuqs/server";

/**
 * What a mail page shows, kept in the URL so a reload, a shared link and the
 * browser's Back button keep the search, the filter, the open mail and the mail being written. Kept
 * out of the "use client" hook file so the server page can read the same keys.
 */
export const mailParams = {
  search: parseAsString,
  filter: parseAsStringLiteral(["unread"]),
  mail: parseAsString,
  /** Whether a mail is being written: an empty one, or the open mail forwarded. */
  compose: parseAsStringLiteral(["new", "forward"]),
};
