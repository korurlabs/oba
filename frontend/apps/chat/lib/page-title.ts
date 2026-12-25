/**
 * Brand shown in every browser tab title, the same one the other Oba apps
 * use, so a user moving between them sees one brand.
 */
const BRAND = "Korur";

/** Tab title of a page that sets no title of its own. */
export const APP_TITLE = `Chat | ${BRAND}`;

/** Next.js metadata title template applied to every page title. */
export const PAGE_TITLE_TEMPLATE = `%s | ${BRAND}`;

/** "{title} | Korur": the same string the template produces on the server. */
export function formatPageTitle(title: string): string {
  return PAGE_TITLE_TEMPLATE.replace("%s", title);
}
