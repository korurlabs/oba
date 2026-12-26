"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { AlertCircle, Check, Crown, Loader2, LogOut, Pencil, Trash2, UserMinus, UserPlus } from "lucide-react";
import { useRouter } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { Input } from "@/components/ui/input";
import {
  useChatDirectConversation,
  useDeleteChatGroup,
  useLeaveChatGroup,
  useRemoveChatGroupMember,
  useRenameChatGroup,
  useChatDirectGone,
} from "../../hooks/use-chat-direct";
import { useChatMeId } from "../../hooks/use-chat-messages";
import { chatUserName } from "../../lib/chat-direct";
import { chatDirectPanel } from "../../lib/chat-direct-panel";
import { CHATS_PATH } from "../../lib/chat-route";
import { CHAT_GROUP_MAX_MEMBERS, CHAT_GROUP_NAME_MAX } from "../../schemas";
import { ChatDirectHeader } from "./chat-direct-header";
import { useChatDirectDisplay } from "./use-direct-display";
import { ChatUserAvatar } from "../chat-user-avatar";

type Confirm = { kind: "leave" } | { kind: "delete" } | { kind: "remove"; userId: string; name: string };

/**
 * A group's info: its name, which the owner renames, and its members, the
 * owner first-marked; the owner adds and removes people and deletes the
 * group, and anyone leaves it. Leaving, removing and deleting each ask first.
 * Leaving or deleting goes back to the channels: the page has nothing left to
 * show.
 */
export function ChatDirectGroupInfo({ channelId, onClose }: { channelId: string; onClose: () => void }) {
  const t = useTranslations("chat.direct");
  const router = useRouter();
  const meId = useChatMeId();
  const { data: group, isError, error } = useChatDirectConversation(channelId);
  // Deleted, left or removed: React Query keeps the last data, so this is checked before it.
  const gone = useChatDirectGone(channelId, isError, error);
  const display = useChatDirectDisplay(meId);
  const rename = useRenameChatGroup();
  const remove = useRemoveChatGroupMember();
  const leave = useLeaveChatGroup();
  const deleteGroup = useDeleteChatGroup();
  const [editingName, setEditingName] = useState(false);
  const [name, setName] = useState("");
  const [confirm, setConfirm] = useState<Confirm | null>(null);

  const toChannels = () => {
    chatDirectPanel.close();
    router.push(CHATS_PATH);
  };
  const back = () => chatDirectPanel.show({ kind: "conversation", id: channelId });
  if (gone || (isError && !group)) {
    return (
      <>
        <ChatDirectHeader title={t("info")} onBack={() => chatDirectPanel.inbox()} onClose={onClose} />
        <div role="alert" className="flex flex-1 flex-col items-center justify-center gap-2 p-6 text-center">
          <AlertCircle className="text-destructive h-6 w-6" />
          <p className="text-foreground text-sm">{gone ? t("gone") : t("loadError")}</p>
          <Button variant="outline" size="sm" onClick={() => chatDirectPanel.inbox()}>
            {t("backToInbox")}
          </Button>
        </div>
      </>
    );
  }
  if (!group) {
    return (
      <>
        <ChatDirectHeader title={t("info")} onBack={back} onClose={onClose} />
        <div className="text-muted-foreground flex flex-1 items-center justify-center gap-2 text-xs">
          <Loader2 className="h-4 w-4 animate-spin" />
          {t("loading")}
        </div>
      </>
    );
  }

  const owner = group.ownerId === meId;
  const title = display.title(group);
  const saveName = () => rename.mutate({ channelId, name: name.trim() }, { onSuccess: () => setEditingName(false) });

  const runConfirmed = () => {
    if (!confirm) return;
    if (confirm.kind === "remove") {
      remove.mutate(
        { channelId, userId: confirm.userId },
        { onSuccess: () => toast.success(t("removed", { name: confirm.name })) },
      );
    } else if (confirm.kind === "leave") {
      leave.mutate(channelId, {
        onSuccess: () => {
          toast.success(t("left"));
          toChannels();
        },
      });
    } else {
      deleteGroup.mutate(channelId, {
        onSuccess: () => {
          toast.success(t("deleted"));
          toChannels();
        },
      });
    }
    setConfirm(null);
  };

  return (
    <>
      <ChatDirectHeader title={t("info")} onBack={back} onClose={onClose} />
      <div className="flex-1 overflow-y-auto">
        <section className="border-border border-b p-4">
          {editingName ? (
            <form
              className="flex items-center gap-2"
              onSubmit={(event) => {
                event.preventDefault();
                saveName();
              }}
            >
              <Input
                value={name}
                onChange={(event) => setName(event.target.value)}
                maxLength={CHAT_GROUP_NAME_MAX}
                placeholder={t("groupNamePlaceholder")}
                aria-label={t("groupName")}
                className="h-8 text-sm"
                autoFocus
              />
              <Button type="submit" size="icon-sm" disabled={rename.isPending} aria-label={t("saveName")}>
                {rename.isPending ? <Loader2 className="animate-spin" /> : <Check />}
              </Button>
            </form>
          ) : (
            <div className="flex items-center gap-2">
              <h3 className="text-foreground min-w-0 flex-1 truncate text-base font-semibold">{title}</h3>
              {owner && (
                <Button
                  variant="ghost"
                  size="icon-sm"
                  onClick={() => {
                    setName(group.name ?? "");
                    setEditingName(true);
                  }}
                  aria-label={t("rename")}
                  title={t("rename")}
                >
                  <Pencil />
                </Button>
              )}
            </div>
          )}
          <p className="text-muted-foreground mt-1 text-xs">
            {t("memberCountOf", { count: group.memberIds.length, max: CHAT_GROUP_MAX_MEMBERS })}
          </p>
        </section>
        <section aria-label={t("members")}>
          <h4 className="text-muted-foreground px-4 pt-3 pb-1 text-[11px] font-semibold tracking-wide uppercase">
            {t("members")}
          </h4>
          <ul>
            {owner && group.memberIds.length < CHAT_GROUP_MAX_MEMBERS && (
              <li>
                <button
                  type="button"
                  onClick={() => chatDirectPanel.show({ kind: "add", id: channelId })}
                  className="hover:bg-muted/60 text-primary flex w-full items-center gap-3 px-4 py-2 text-left text-sm"
                >
                  <span className="flex h-8 w-8 items-center justify-center">
                    <UserPlus className="h-4 w-4" />
                  </span>
                  {t("addPeople")}
                </button>
              </li>
            )}
            {/* The owner first, then the others longest-standing first. */}
            {[...group.memberIds]
              .sort((a, b) => Number(b === group.ownerId) - Number(a === group.ownerId))
              .map((userId) => {
                const user = group.users[userId];
                const memberName = chatUserName(user) || t("unknownMember");
                const isOwner = userId === group.ownerId;
                return (
                  <li key={userId} className="flex items-center gap-3 px-4 py-2">
                    <ChatUserAvatar
                      userId={userId}
                      user={{
                        firstName: user?.firstName ?? undefined,
                        lastName: user?.lastName ?? undefined,
                        email: user?.email ?? undefined,
                      }}
                      size="sm"
                      showName={false}
                    />
                    <span className="text-foreground min-w-0 flex-1 truncate text-sm">
                      {userId === meId ? t("me", { name: memberName }) : memberName}
                    </span>
                    {isOwner && (
                      <span className="text-muted-foreground inline-flex items-center gap-1 text-xs">
                        <Crown className="h-3.5 w-3.5" aria-hidden />
                        {t("owner")}
                      </span>
                    )}
                    {owner && userId !== meId && (
                      <Button
                        variant="ghost"
                        size="icon-sm"
                        onClick={() => setConfirm({ kind: "remove", userId, name: memberName })}
                        aria-label={t("remove", { name: memberName })}
                        title={t("remove", { name: memberName })}
                      >
                        <UserMinus />
                      </Button>
                    )}
                  </li>
                );
              })}
          </ul>
        </section>
        <section className="border-border mt-2 flex flex-col border-t py-2">
          <button
            type="button"
            onClick={() => setConfirm({ kind: "leave" })}
            className="text-destructive hover:bg-destructive/5 flex items-center gap-3 px-4 py-2 text-left text-sm"
          >
            <LogOut className="h-4 w-4" aria-hidden />
            {t("leave")}
          </button>
          {owner && (
            <button
              type="button"
              onClick={() => setConfirm({ kind: "delete" })}
              className="text-destructive hover:bg-destructive/5 flex items-center gap-3 px-4 py-2 text-left text-sm"
            >
              <Trash2 className="h-4 w-4" aria-hidden />
              {t("delete")}
            </button>
          )}
        </section>
      </div>
      <AlertDialog open={!!confirm} onOpenChange={(open) => !open && setConfirm(null)}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>
              {confirm?.kind === "remove"
                ? t("removeTitle", { name: confirm.name })
                : confirm?.kind === "delete"
                  ? t("deleteTitle")
                  : t("leaveTitle")}
            </AlertDialogTitle>
            <AlertDialogDescription>
              {confirm?.kind === "remove"
                ? t("removeBody", { name: confirm.name })
                : confirm?.kind === "delete"
                  ? t("deleteBody")
                  : owner
                    ? t("leaveOwnerBody")
                    : t("leaveBody")}
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>{t("cancel")}</AlertDialogCancel>
            <AlertDialogAction className="bg-error hover:bg-error/90 text-white" onClick={runConfirmed}>
              {confirm?.kind === "remove" ? t("removeConfirm") : confirm?.kind === "delete" ? t("delete") : t("leave")}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </>
  );
}
