/** The route of the drill register, for the sidebar and the old path's redirect. */
export const DRILLS_PATH = "/drills";

/**
 * The drill register with the query of a link to its old path,
 * `/disaster-drills`, so a saved link keeps its filters after the redirect.
 */
export function drillsHrefWithQuery(
  searchParams: Record<string, string | string[] | undefined>
): string {
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries(searchParams)) {
    if (value === undefined) continue;
    for (const item of Array.isArray(value) ? value : [value]) query.append(key, item);
  }
  const serialized = query.toString();
  return serialized ? `${DRILLS_PATH}?${serialized}` : DRILLS_PATH;
}
