"use client";

import { useMemo, useState } from "react";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { Loader2, Search } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Input } from "@/components/ui/input";
import { UserAvatar } from "@/components/ui/user-avatar";
import { hasKazanAccess } from "@/lib/kazan-member-access";
import {
  useAddChatGroupMembers,
  useChatDirectConversation,
  useCreateChatGroup,
  useOpenChatDirect,
} from "../../hooks/use-chat-direct";
import { useChatMeId, useChatMembers } from "../../hooks/use-chat-messages";
import { chatDirectPanel } from "../../lib/chat-direct-panel";
import { CHAT_GROUP_MAX_MEMBERS, CHAT_GROUP_NAME_MAX, type ChatMemberResponse } from "../../schemas";
import { memberDisplayName } from "../chat-channel-dialog";
import { ChatDirectHeader } from "./chat-direct-header";

export type ChatDirectPickerMode = { kind: "new" } | { kind: "add"; channelId: string };

/**
 * Picks people. For a new message: one person opens the direct message with
 * them, two or more create a group (with an optional name) the reader owns.
 * For a group: the owner adds the picked people. A guest or a member without
 * Kazan is listed but cannot be picked, since the server refuses them; a group
 * holds at most 32 people.
 */
export function ChatDirectPeoplePicker({ mode, onClose }: { mode: ChatDirectPickerMode; onClose: () => void }) {
  const t = useTranslations("chat.direct");
  const meId = useChatMeId();
  const { data: members, isPending } = useChatMembers();
  const group = useChatDirectConversation(mode.kind === "add" ? mode.channelId : null).data;
  const openDirect = useOpenChatDirect();
  const createGroup = useCreateChatGroup();
  const addMembers = useAddChatGroupMembers();
  const [search, setSearch] = useState("");
  const [selected, setSelected] = useState<string[]>([]);
  const [name, setName] = useState("");

  const inGroup = useMemo(() => new Set(group?.memberIds ?? []), [group]);
  // The reader is in every conversation already; the ones in the group are not offered again.
  const room = mode.kind === "add" ? CHAT_GROUP_MAX_MEMBERS - inGroup.size : CHAT_GROUP_MAX_MEMBERS - 1;
  const candidates = (members ?? []).filter((member) => member.userId !== meId && !inGroup.has(member.userId));
  const needle = search.trim().toLowerCase();
  const shown = needle
    ? candidates.filter(
        (member) =>
          memberDisplayName(member).toLowerCase().includes(needle) ||
          (member.email ?? "").toLowerCase().includes(needle),
      )
    : candidates;
  const full = selected.length >= room;
  const pending = openDirect.isPending || createGroup.isPending || addMembers.isPending;

  const pickable = (member: ChatMemberResponse) => member.role !== "GUEST" && hasKazanAccess(member);
  const toggle = (userId: string) =>
    setSelected((current) =>
      current.includes(userId)
        ? current.filter((value) => value !== userId)
        : current.length < room
          ? [...current, userId]
          : current,
    );

  const submit = () => {
    if (mode.kind === "add") {
      addMembers.mutate(
        { channelId: mode.channelId, userIds: selected },
        {
          onSuccess: () => {
            toast.success(t("added", { count: selected.length }));
            chatDirectPanel.show({ kind: "info", id: mode.channelId });
          },
        },
      );
      return;
    }
    const [only] = selected;
    if (selected.length === 1 && only) {
      openDirect.mutate(only, {
        onSuccess: (conversation) => chatDirectPanel.show({ kind: "conversation", id: conversation.id }),
      });
      return;
    }
    createGroup.mutate(
      { name: name.trim() || null, userIds: selected },
      { onSuccess: (conversation) => chatDirectPanel.show({ kind: "conversation", id: conversation.id }) },
    );
  };

  const title = mode.kind === "add" ? t("addPeople") : t("newMessage");
  const submitLabel =
    mode.kind === "add" ? t("add") : selected.length > 1 ? t("createGroup") : t("startChat");
  const back = () =>
    mode.kind === "add" ? chatDirectPanel.show({ kind: "info", id: mode.channelId }) : chatDirectPanel.inbox();

  return (
    <>
      <ChatDirectHeader title={title} onBack={back} onClose={onClose} />
      <div className="border-border relative border-b px-3 py-2">
        <Search className="text-muted-foreground absolute top-1/2 left-5 h-4 w-4 -translate-y-1/2" aria-hidden />
        <Input
          value={search}
          onChange={(event) => setSearch(event.target.value)}
          placeholder={t("peopleSearch")}
          aria-label={t("peopleSearch")}
          className="h-8 pl-8 text-sm"
          autoFocus
        />
      </div>
      {mode.kind === "new" && (
        <p className="text-muted-foreground border-border border-b px-3 py-2 text-xs">{t("pickerHint")}</p>
      )}
      {isPending ? (
        <div className="text-muted-foreground flex flex-1 items-center justify-center gap-2 text-xs">
          <Loader2 className="h-4 w-4 animate-spin" />
          {t("loading")}
        </div>
      ) : (
        <ul className="flex-1 overflow-y-auto" aria-label={t("peopleLabel")}>
          {shown.length === 0 && <li className="text-muted-foreground p-6 text-center text-xs">{t("noPeople")}</li>}
          {shown.map((member) => {
            const checked = selected.includes(member.userId);
            const disabled = !pickable(member) || (!checked && full);
            const id = `direct-pick-${member.userId}`;
            return (
              <li key={member.userId}>
                <label
                  htmlFor={id}
                  className={cn(
                    "hover:bg-muted/60 flex cursor-pointer items-center gap-3 px-3 py-2",
                    disabled && "cursor-not-allowed opacity-50",
                  )}
                >
                  <Checkbox
                    id={id}
                    checked={checked}
                    disabled={disabled}
                    onCheckedChange={() => toggle(member.userId)}
                  />
                  <UserAvatar
                    user={{
                      firstName: member.firstName ?? undefined,
                      lastName: member.lastName ?? undefined,
                      email: member.email ?? undefined,
                    }}
                    size="sm"
                    showName={false}
                  />
                  <span className="min-w-0 flex-1">
                    <span className="text-foreground block truncate text-sm">{memberDisplayName(member)}</span>
                    {!pickable(member) && (
                      <span className="text-muted-foreground block truncate text-xs">{t("cannotMessage")}</span>
                    )}
                  </span>
                  {member.online && <span className="h-2 w-2 shrink-0 rounded-full bg-emerald-500" aria-hidden />}
                </label>
              </li>
            );
          })}
        </ul>
      )}
      <footer className="border-border flex shrink-0 flex-col gap-2 border-t p-3">
        {mode.kind === "new" && selected.length > 1 && (
          <Input
            value={name}
            onChange={(event) => setName(event.target.value)}
            maxLength={CHAT_GROUP_NAME_MAX}
            placeholder={t("groupNamePlaceholder")}
            aria-label={t("groupName")}
            className="h-8 text-sm"
          />
        )}
        <div className="flex items-center justify-between gap-2">
          <span className="text-muted-foreground text-xs" aria-live="polite">
            {full ? t("groupFull", { max: CHAT_GROUP_MAX_MEMBERS }) : t("selected", { count: selected.length })}
          </span>
          <Button size="sm" onClick={submit} disabled={selected.length === 0 || pending}>
            {pending && <Loader2 className="animate-spin" />}
            {submitLabel}
          </Button>
        </div>
      </footer>
    </>
  );
}
