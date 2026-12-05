"use client";

import { useMemo, useState } from "react";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { Forward, Hash, Loader2, Lock, MessageCircle, Search, Users } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { useChatChannels } from "../hooks/use-chat-channels";
import { useChatDirectConversations, useForwardChatMessage } from "../hooks/use-chat-direct";
import { useChatMeId } from "../hooks/use-chat-messages";
import { chatDirectTitle, chatForwardTargets, type ChatForwardTarget } from "../lib/chat-direct";
import { CHAT_FORWARD_MAX_TARGETS, ChatChannelVisibility, type ChatMessageResponse } from "../schemas";

interface ChatForwardDialogProps {
  /** The message to forward; null keeps the dialog closed. */
  message: ChatMessageResponse | null;
  onClose: () => void;
}

/**
 * Forwards a message to up to five conversations: the reader's direct
 * messages and group chats first, most recent first, then the channels the
 * reader is in. Each gets a copy by the reader, marked forwarded; it names
 * neither the original author nor where it came from.
 */
export function ChatForwardDialog({ message, onClose }: ChatForwardDialogProps) {
  const t = useTranslations("chat.forward");
  return (
    <Dialog open={!!message} onOpenChange={(open) => !open && onClose()}>
      <DialogContent className="sm:max-w-[440px]">
        <DialogHeader>
          <DialogTitle>{t("title")}</DialogTitle>
          <DialogDescription>{t("description", { max: CHAT_FORWARD_MAX_TARGETS })}</DialogDescription>
        </DialogHeader>
        {message && <ForwardBody message={message} onClose={onClose} />}
      </DialogContent>
    </Dialog>
  );
}

function ForwardBody({ message, onClose }: { message: ChatMessageResponse; onClose: () => void }) {
  const t = useTranslations("chat.forward");
  const tDirect = useTranslations("chat.direct");
  const meId = useChatMeId();
  const { data: channels } = useChatChannels();
  const { data: conversations, isPending } = useChatDirectConversations();
  const forward = useForwardChatMessage();
  const [search, setSearch] = useState("");
  const [selected, setSelected] = useState<string[]>([]);

  const privateIds = useMemo(
    () =>
      new Set(
        (channels ?? [])
          .filter((channel) => channel.visibility === ChatChannelVisibility.PRIVATE)
          .map((channel) => channel.id),
      ),
    [channels],
  );
  const targets = useMemo(
    () =>
      chatForwardTargets(channels, conversations, (conversation) =>
        chatDirectTitle(conversation, meId, {
          unknownMember: tDirect("unknownMember"),
          more: (names, count) => tDirect("titleMore", { names, count }),
          emptyGroup: tDirect("emptyGroup"),
        }),
      ),
    [channels, conversations, meId, tDirect],
  );
  const needle = search.trim().toLowerCase();
  const shown = needle ? targets.filter((target) => target.title.toLowerCase().includes(needle)) : targets;
  const full = selected.length >= CHAT_FORWARD_MAX_TARGETS;

  const toggle = (id: string) =>
    setSelected((current) =>
      current.includes(id)
        ? current.filter((value) => value !== id)
        : current.length < CHAT_FORWARD_MAX_TARGETS
          ? [...current, id]
          : current,
    );

  const send = () =>
    forward.mutate(
      { messageId: message.id, channelIds: selected },
      {
        onSuccess: () => {
          toast.success(t("sent", { count: selected.length }));
          onClose();
        },
      },
    );

  const icon = (target: ChatForwardTarget) => {
    if (target.kind === "group") return Users;
    if (target.kind === "direct") return MessageCircle;
    return privateIds.has(target.id) ? Lock : Hash;
  };

  return (
    <div className="flex flex-col gap-3">
      <div className="relative">
        <Search className="text-muted-foreground absolute top-1/2 left-2.5 h-4 w-4 -translate-y-1/2" aria-hidden />
        <Input
          value={search}
          onChange={(event) => setSearch(event.target.value)}
          placeholder={t("search")}
          aria-label={t("search")}
          className="pl-8"
          autoFocus
        />
      </div>
      {isPending && !channels ? (
        <div className="text-muted-foreground flex items-center justify-center gap-2 py-8 text-xs">
          <Loader2 className="h-4 w-4 animate-spin" />
          {t("loading")}
        </div>
      ) : shown.length === 0 ? (
        <p className="text-muted-foreground py-6 text-center text-xs">{t("empty")}</p>
      ) : (
        <ul className="-mx-2 flex max-h-[45vh] flex-col overflow-y-auto" aria-label={t("listLabel")}>
          {shown.map((target) => {
            const checked = selected.includes(target.id);
            const Icon = icon(target);
            const id = `forward-${target.id}`;
            return (
              <li key={target.id}>
                <label
                  htmlFor={id}
                  className={cn(
                    "hover:bg-muted/60 flex cursor-pointer items-center gap-3 px-2 py-2",
                    !checked && full && "cursor-not-allowed opacity-50",
                  )}
                >
                  <Checkbox
                    id={id}
                    checked={checked}
                    disabled={!checked && full}
                    onCheckedChange={() => toggle(target.id)}
                  />
                  <Icon className="text-muted-foreground h-4 w-4 shrink-0" aria-hidden />
                  <span className="min-w-0 flex-1 truncate text-sm">{target.title}</span>
                </label>
              </li>
            );
          })}
        </ul>
      )}
      <DialogFooter className="items-center gap-2 sm:justify-between">
        <span className="text-muted-foreground text-xs" aria-live="polite">
          {t("selected", { count: selected.length, max: CHAT_FORWARD_MAX_TARGETS })}
        </span>
        <Button onClick={send} disabled={selected.length === 0 || forward.isPending}>
          {forward.isPending ? <Loader2 className="h-4 w-4 animate-spin" /> : <Forward className="h-4 w-4" />}
          {t("send")}
        </Button>
      </DialogFooter>
    </div>
  );
}
