"use client";

import { useState, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { Mail } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";
import { Popover, PopoverContent, PopoverTrigger } from "@oba/ui/sky/popover";
import { UserAvatar } from "@/components/ui/user-avatar";
import { useChatMeId, useChatMembers } from "../hooks/use-chat-messages";
import { chatUserName } from "../lib/chat-direct";

interface ChatUserCardProps {
  userId: string | null | undefined;
  /** The avatar or the name the card opens from. */
  children: ReactNode;
  /** Shown while the member list does not name the user (a former member). */
  fallbackName?: string;
  className?: string;
  /** Where the card opens; beside a list it opens to the left so the list stays visible. */
  side?: "bottom" | "left";
}

/**
 * A person's card, opened from their avatar or name on a message, a daily
 * update or a pull request share, as in Teams: who they are, whether they are
 * online, their role and email. Direct messages live in the Chat app, so the
 * card offers none.
 */
export function ChatUserCard({ userId, children, fallbackName, className, side = "bottom" }: ChatUserCardProps) {
  const [open, setOpen] = useState(false);
  if (!userId) return <>{children}</>;
  return (
    <Popover open={open} onOpenChange={setOpen}>
      <PopoverTrigger asChild>
        <button
          type="button"
          className={cn(
            "focus-visible:ring-ring cursor-pointer rounded-sm text-left outline-none hover:underline focus-visible:ring-2",
            className,
          )}
          data-chat-user-card=""
        >
          {children}
        </button>
      </PopoverTrigger>
      <PopoverContent
        side={side}
        align="start"
        className="w-80 p-0"
        onOpenAutoFocus={(event) => event.preventDefault()}
      >
        {open && <CardBody userId={userId} fallbackName={fallbackName} />}
      </PopoverContent>
    </Popover>
  );
}

function CardBody({ userId, fallbackName }: { userId: string; fallbackName: string | undefined }) {
  const t = useTranslations("chat.userCard");
  const meId = useChatMeId();
  const { data: members } = useChatMembers();

  const member = members?.find((candidate) => candidate.userId === userId);
  const name = chatUserName(member ?? undefined) || fallbackName || t("unknown");
  const me = userId === meId;

  return (
    <div className="flex flex-col">
      <div className="flex items-center gap-3 p-4">
        <span className="relative">
          <UserAvatar
            user={{
              firstName: member?.firstName ?? undefined,
              lastName: member?.lastName ?? undefined,
              email: member?.email ?? undefined,
            }}
            name={name}
            size="lg"
            showName={false}
            online={member?.online}
          />
        </span>
        <div className="min-w-0 flex-1">
          <p className="text-foreground truncate text-sm font-semibold">{me ? t("you", { name }) : name}</p>
          <p className="text-muted-foreground text-xs">
            {member ? (member.online ? t("online") : t("offline")) : t("formerMember")}
            {member?.role && <> · {t(`role.${member.role}`)}</>}
          </p>
        </div>
      </div>
      {member?.email && (
        <a
          href={`mailto:${member.email}`}
          className="border-border text-primary hover:bg-muted/50 flex items-center gap-2 border-t px-4 py-3 text-xs"
        >
          <Mail className="h-4 w-4" aria-hidden />
          <span className="truncate">{member.email}</span>
        </a>
      )}
    </div>
  );
}
