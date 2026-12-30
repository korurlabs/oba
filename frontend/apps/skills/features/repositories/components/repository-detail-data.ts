import { scopeValue } from "@/features/scope/components/scope-data";

/** How many rows each section of the repository page shows; its "All" link opens the rest. */
export const REPOSITORY_PAGE_ROWS = { sessions: 10, plans: 5, lessons: 5, releases: 5 } as const;

/**
 * The full lists one repository's page sums up, each filtered on the
 * repository through the query value its page reads, so a reader can go from
 * the summary to everything behind it.
 */
export function repositoryListHrefs(repositoryId: string): {
  sessions: string;
  plans: string;
  lessons: string;
  releases: string;
  files: string;
} {
  const id = encodeURIComponent(repositoryId);
  return {
    sessions: `/?repositoryId=${id}`,
    // The plans list opens on the plans that wait for review; this page lists every plan.
    plans: `/plans?repositoryId=${id}&reviewState=ALL`,
    lessons: `/lessons?repositoryId=${id}`,
    releases: `/changes?view=releases&repository=${id}`,
    files: `/rules?scope=${encodeURIComponent(scopeValue({ kind: "REPOSITORY", repositoryId }))}`,
  };
}
