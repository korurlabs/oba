"use client";

import { useState, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { Loader2, Mail, MessageCircle, Send } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { UserAvatar } from "@/components/ui/user-avatar";
import { hasKazanAccess } from "@/lib/kazan-member-access";
import { useQuickChatDirectMessage } from "../hooks/use-chat-direct";
import { useChatMeId, useChatMembers } from "../hooks/use-chat-messages";
import { chatUserName } from "../lib/chat-direct";
import { CHAT_MESSAGE_MAX_LENGTH } from "../schemas";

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
 * online, their role and email, and a quick message. Sending it, or Message,
 * opens the direct message with them in the panel at its newest message.
 * Nobody can message themself, an agent or a guest, or a member without
 * Kazan, so the card leaves the message out for them.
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
        {open && <CardBody userId={userId} fallbackName={fallbackName} onDone={() => setOpen(false)} />}
      </PopoverContent>
    </Popover>
  );
}

function CardBody({
  userId,
  fallbackName,
  onDone,
}: {
  userId: string;
  fallbackName: string | undefined;
  onDone: () => void;
}) {
  const t = useTranslations("chat.userCard");
  const meId = useChatMeId();
  const { data: members } = useChatMembers();
  const quick = useQuickChatDirectMessage();
  const [text, setText] = useState("");

  const member = members?.find((candidate) => candidate.userId === userId);
  const name = chatUserName(member ?? undefined) || fallbackName || t("unknown");
  const me = userId === meId;
  // The member list holds people only, so an agent is never in it.
  const messageable = !!member && !me && member.role !== "GUEST" && hasKazanAccess(member);
  const send = () => quick.mutate({ userId, text }, { onSuccess: () => onDone() });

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
          />
          {member && (
            <span
              className={cn(
                "ring-background absolute right-0 bottom-0 h-3 w-3 rounded-full ring-2",
                member.online ? "bg-emerald-500" : "bg-muted-foreground/50",
              )}
              aria-hidden
            />
          )}
        </span>
        <div className="min-w-0 flex-1">
          <p className="text-foreground truncate text-sm font-semibold">{me ? t("you", { name }) : name}</p>
          <p className="text-muted-foreground text-xs">
            {member ? (member.online ? t("online") : t("offline")) : t("formerMember")}
            {member?.role && <> · {t(`role.${member.role}`)}</>}
          </p>
        </div>
        {messageable && (
          <Button
            variant="ghost"
            size="icon-sm"
            onClick={() => quick.mutate({ userId, text: "" }, { onSuccess: () => onDone() })}
            disabled={quick.isPending}
            aria-label={t("message", { name })}
            title={t("message", { name })}
          >
            <MessageCircle />
          </Button>
        )}
      </div>
      {messageable && (
        <form
          className="border-border flex items-center gap-2 border-t px-4 py-3"
          onSubmit={(event) => {
            event.preventDefault();
            if (text.trim()) send();
          }}
        >
          <Input
            value={text}
            onChange={(event) => setText(event.target.value)}
            maxLength={CHAT_MESSAGE_MAX_LENGTH}
            placeholder={t("quickMessage")}
            aria-label={t("quickMessage")}
            className="h-9 text-sm"
            autoFocus
          />
          <Button
            type="submit"
            variant="ghost"
            size="icon-sm"
            disabled={!text.trim() || quick.isPending}
            aria-label={t("send")}
            title={t("send")}
          >
            {quick.isPending ? <Loader2 className="animate-spin" /> : <Send />}
          </Button>
        </form>
      )}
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
