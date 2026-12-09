/**
 * The server prefetch of a compliance item page. Imported by server
 * components only.
 */

import type { QueryClient } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { isKazanClosedOnServer } from "@/components/layout/kazan-access-server";
import { isComplianceClosedOnServer } from "./compliance-access-server";

/**
 * A query client holding the "me" query, which decides whether the write
 * buttons show, and what `prefetchItem` puts in it: the lookup of the item
 * under the exact key the client view reads, so the page renders with data
 * in the first HTML payload. Both are best effort: on a failure the client
 * fetches through its hooks and shows the server's answer, the not-found
 * state included. The item is skipped without Kazan in the organization and
 * for a guest: the API would refuse it, and the no-access panel takes the
 * place of the page.
 */
export async function prefetchComplianceDetail(
  label: string,
  prefetchItem: (queryClient: QueryClient) => Promise<void>
): Promise<QueryClient> {
  const queryClient = makeQueryClient();
  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, label);

  if (!(await isKazanClosedOnServer()) && !(await isComplianceClosedOnServer())) {
    try {
      await prefetchItem(queryClient);
    } catch (error) {
      const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
      console.error(`[${label}] prefetch failed, client will refetch:`, message);
    }
  }
  return queryClient;
}
