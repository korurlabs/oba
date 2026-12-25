import { isApiError } from "@oba/shared/api/axios";

/**
 * The 422 refusal of a write that attaches a member who cannot open Chat in
 * the organization: a channel or direct conversation member, or a mention.
 */
export const MEMBER_WITHOUT_CHAT_ACCESS_CODE = "APP_VAL_002";

/**
 * True when the member lists of the API mark this member as able to open
 * Chat. A response without the flag counts as no access, as a missing app
 * list of the current user does, so a picker never offers a member the
 * server may refuse.
 */
export function hasChatAccess(member: { chatAccess?: boolean }): boolean {
  return member.chatAccess === true;
}

/** True when the server refused a write because a picked member has no Chat access. */
export function isMemberWithoutChatAccessError(error: unknown): boolean {
  return isApiError(error, MEMBER_WITHOUT_CHAT_ACCESS_CODE);
}
