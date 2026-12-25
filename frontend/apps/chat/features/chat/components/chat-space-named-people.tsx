"use client";

import { useTranslations } from "next-intl";
import { X } from "lucide-react";
import { toast } from "sonner";
import { Button } from "@oba/ui/sky/button";
import { useRemoveChatSpaceMember } from "../hooks/use-chat-space-mutations";
import { chatUserName } from "../lib/chat-direct";
import type { ChatSpaceResponse } from "../schemas";

/**
 * The people named on a space, each with a button that removes them at once
 * (OWNER and ADMIN). Someone who left the organization is still named on it,
 * so they show by name too and can be removed.
 */
export function ChatSpaceNamedPeople({
  space,
  disabled,
  onRemove,
}: {
  space: ChatSpaceResponse;
  disabled: boolean;
  /** Called at the click, before the answer, so that picking the person again afterwards counts. */
  onRemove: (userId: string) => void;
}) {
  const t = useTranslations("chat.spaces.dialog");
  const tUser = useTranslations("chat.userCard");
  const removeMember = useRemoveChatSpaceMember();
  if (space.memberIds.length === 0) return null;

  const remove = (userId: string, name: string) => {
    onRemove(userId);
    removeMember.mutate({ spaceId: space.id, userId }, { onSuccess: () => toast.success(t("personRemoved", { name })) });
  };

  return (
    <section className="flex flex-col gap-2">
      <span className="text-sm font-medium">{t("named")}</span>
      <ul className="divide-border flex max-h-40 flex-col divide-y divide-dashed overflow-y-auto">
        {space.memberIds.map((userId) => {
          const user = space.users[userId];
          const name = chatUserName(user) || tUser("unknown");
          return (
            <li key={userId} className="flex h-9 shrink-0 items-center gap-2 text-sm">
              <span className="min-w-0 flex-1 truncate">{name}</span>
              {user?.member === false && (
                <span className="text-muted-foreground shrink-0 text-xs">{tUser("formerMember")}</span>
              )}
              <Button
                type="button"
                variant="ghost"
                size="icon"
                className="size-7"
                aria-label={t("removePerson", { name })}
                disabled={disabled || removeMember.isPending}
                onClick={() => remove(userId, name)}
              >
                <X className="size-3.5" />
              </Button>
            </li>
          );
        })}
      </ul>
    </section>
  );
}
