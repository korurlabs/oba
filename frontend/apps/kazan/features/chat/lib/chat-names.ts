import { getDisplayName } from "@/components/ui/user-avatar";
import type { ChatMemberResponse } from "../schemas";

/** First and last name, else the email; empty when the user has neither. */
export function chatUserName(
  user: { firstName?: string | null; lastName?: string | null; email?: string | null } | undefined,
): string {
  if (!user) return "";
  const name = [user.firstName, user.lastName]
    .filter((part): part is string => !!part && part.trim().length > 0)
    .join(" ")
    .trim();
  return name || user.email || "";
}

/** A member's name as the pickers and filters list it. */
export function memberDisplayName(member: ChatMemberResponse): string {
  return getDisplayName({
    firstName: member.firstName ?? undefined,
    lastName: member.lastName ?? undefined,
    email: member.email ?? undefined,
  });
}
