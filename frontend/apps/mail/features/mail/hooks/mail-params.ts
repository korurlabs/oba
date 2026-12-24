import { parseAsString, parseAsStringLiteral } from "nuqs/server";

/**
 * What a mail page shows, kept in the URL so a reload, a shared link and the
 * browser's Back button keep the search, the filter and the open mail. Kept
 * out of the "use client" hook file so the server page can read the same keys.
 */
export const mailParams = {
  search: parseAsString,
  filter: parseAsStringLiteral(["unread"]),
  mail: parseAsString,
};
