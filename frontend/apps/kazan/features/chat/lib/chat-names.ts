import { getDisplayName } from "@/components/ui/user-avatar";
import type { ChatMemberResponse } from "../schemas";

/** A member's name as the pickers and filters list it. */
export function memberDisplayName(member: ChatMemberResponse): string {
  return getDisplayName({
    firstName: member.firstName ?? undefined,
    lastName: member.lastName ?? undefined,
    email: member.email ?? undefined,
  });
}
