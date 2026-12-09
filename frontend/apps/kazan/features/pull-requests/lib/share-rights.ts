import { isAgent } from "@/lib/agent-member";
import type { PullRequestShareResponse } from "../schemas";

/**
 * True when the reader may edit or delete a share: its author, or an OWNER or
 * ADMIN of the organization when an agent posted it, so a person can update
 * or remove an agent's card, for instance once its pull request is closed.
 * The server applies the same rule and refuses anyone else.
 */
export function canManageShare(
  share: Pick<PullRequestShareResponse, "authorId" | "authorKind">,
  userId: string | undefined,
  isOrganizationAdmin: boolean,
): boolean {
  if (!!userId && userId === share.authorId) return true;
  return isOrganizationAdmin && isAgent({ kind: share.authorKind });
}
