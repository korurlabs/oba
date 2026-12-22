import { api } from "../../../api/client";
import type { ApiResponse } from "../../../schema";
import { MENTION_ROUTES } from "../constants/api-routes";
import type { MentionKey, MentionSource, MentionTarget, MentionTargetParams } from "../schemas";

/**
 * Names the organization on the request itself, because not every app keeps
 * its organization in the session the shared client reads. An empty id is
 * refused: the client treats an empty header as absent and would silently
 * answer for the session's organization instead.
 */
function organizationConfig(organizationId: string) {
  if (organizationId === "") {
    throw new Error("A mention request needs an organization id");
  }
  return { headers: { "X-Organization-ID": organizationId } };
}

/**
 * The items that mention the target, newest first. A target the member cannot
 * read answers `MEN_NOT_001`.
 */
export async function listMentionedIn(organizationId: string, target: MentionKey) {
  const res = await api.get<ApiResponse<MentionSource[]>>(MENTION_ROUTES.mentionedIn, {
    ...organizationConfig(organizationId),
    params: { type: target.type, id: target.id },
  });
  return res.data;
}

/**
 * The items the member can mention that match the search, grouped by type.
 * `types` repeats as `?types=USER&types=TICKET`, the form the other clients
 * of this API use, instead of the default `types[]=` form.
 */
export async function listMentionTargets(organizationId: string, params: MentionTargetParams) {
  const res = await api.get<ApiResponse<MentionTarget[]>>(MENTION_ROUTES.targets, {
    ...organizationConfig(organizationId),
    params,
    paramsSerializer: { indexes: null },
  });
  return res.data;
}

/**
 * The current label and link of each item. The server leaves out items the
 * member cannot read, and refuses an empty list or more than 100 items.
 */
export async function resolveMentions(organizationId: string, items: MentionKey[]) {
  const res = await api.post<ApiResponse<MentionTarget[]>>(
    MENTION_ROUTES.resolve,
    { items },
    organizationConfig(organizationId)
  );
  return res.data;
}
