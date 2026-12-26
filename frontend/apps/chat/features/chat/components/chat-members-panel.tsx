"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import { AlertCircle, Loader2 } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";
import { Button } from "@oba/ui/sky/button";
import { getDisplayName } from "@/components/ui/user-avatar";
import { ChatPanelHeading } from "./chat-side-panel";
import { ChatUserAvatar } from "./chat-user-avatar";
import { ChatUserCard } from "./chat-user-card";
import { useChatMembers } from "../hooks/use-chat-messages";
import { chatPersonTone } from "../lib/chat-person-tone";
import type { ChatMemberResponse } from "../schemas";

function memberUser(member: ChatMemberResponse) {
  return {
    firstName: member.firstName ?? undefined,
    lastName: member.lastName ?? undefined,
    email: member.email ?? undefined,
  };
}

/**
 * Who reads the open channel, online first, each with a green dot while one
 * of their sockets is connected. A channel is read by the readers of its
 * space. The server sorts the same way, but PRESENCE signals patch `online`
 * in place, so the groups are rebuilt here on every change.
 */
export function ChatMembersPanel({ channelId }: { channelId: string }) {
  const t = useTranslations("chat.members");
  const {
    data: listed,
    error,
    isPending,
    isError,
    isFetching,
    refetch,
  } = useChatMembers({ channelId });
  // PRESENCE signals patch the organization's list; the channel's list takes `online` from it.
  const { data: organizationMembers } = useChatMembers();
  const members = useMemo(() => {
    if (!listed || !organizationMembers) return listed;
    const online = new Map(organizationMembers.map((member) => [member.userId, member.online]));
    return listed.map((member) => ({
      ...member,
      online: online.get(member.userId) ?? member.online,
    }));
  }, [listed, organizationMembers]);

  const groups = useMemo(() => {
    const byName = (a: ChatMemberResponse, b: ChatMemberResponse) =>
      getDisplayName(memberUser(a)).localeCompare(getDisplayName(memberUser(b)), undefined, {
        sensitivity: "base",
      });
    const all = members ?? [];
    return {
      online: all.filter((member) => member.online).sort(byName),
      offline: all.filter((member) => !member.online).sort(byName),
    };
  }, [members]);

  if (isPending) {
    return (
      <div className="text-muted-foreground flex items-center justify-center gap-2 py-8 text-xs">
        <Loader2 className="h-4 w-4 animate-spin" />
        {t("loading")}
      </div>
    );
  }

  if (isError && !members) {
    return (
      <div role="alert" className="flex flex-col items-center gap-2 py-6 text-center">
        <AlertCircle className="text-destructive h-5 w-5" />
        <p className="text-foreground text-xs font-medium">{t("loadError")}</p>
        {error?.message && <p className="text-muted-foreground text-xs">{error.message}</p>}
        <Button
          variant="outline"
          size="sm"
          className="h-7"
          disabled={isFetching}
          onClick={() => void refetch()}
        >
          {t("retry")}
        </Button>
      </div>
    );
  }

  if (!members || members.length === 0) {
    return <p className="text-muted-foreground py-8 text-center text-xs">{t("empty")}</p>;
  }

  return (
    <div className="flex flex-col">
      {groups.online.length > 0 && (
        <MemberGroup marked title={t("online", { count: groups.online.length })} members={groups.online} />
      )}
      {groups.offline.length > 0 && (
        <MemberGroup
          title={t("offline", { count: groups.offline.length })}
          members={groups.offline}
        />
      )}
    </div>
  );
}

function MemberGroup({
  title,
  members,
  marked = false,
}: {
  title: string;
  members: ChatMemberResponse[];
  marked?: boolean;
}) {
  const t = useTranslations("chat.members");
  const tRoles = useTranslations("organizationRoles");

  return (
    <section>
      <div className="flex pt-3 pb-1.5">
        <ChatPanelHeading marked={marked}>{title}</ChatPanelHeading>
      </div>
      <ul className="flex flex-col">
        {members.map((member) => {
          const user = memberUser(member);
          const name = getDisplayName(user);
          const email = member.email !== name ? member.email : null;
          const detail = member.role === "MEMBER" ? email : tRoles(member.role);
          return (
            <li key={member.userId}>
              {/* The person's card: who they are, Message and a quick message. */}
              <ChatUserCard
                userId={member.userId}
                fallbackName={name}
                side="left"
                className={cn(
                  "hover:bg-chat-hover focus-visible:ring-chat-blue flex h-10 w-full items-center gap-2.5 rounded-[2px] px-1.5 hover:no-underline",
                  !member.online && "opacity-50 focus-visible:opacity-100 hover:opacity-100",
                )}
              >
                <ChatUserAvatar
                  userId={member.userId}
                  user={user}
                  size="md"
                  avatarClassName="size-7"
                  fallbackClassName="text-[10px]"
                  showName={false}
                  online={member.online}
                />
                <span className="flex min-w-0 flex-col leading-[1.3]">
                  <span className={cn("truncate text-[13px] font-medium", chatPersonTone(member.userId).name)}>
                    {name}
                    <span className="sr-only">
                      , {member.online ? t("statusOnline") : t("statusOffline")}
                    </span>
                  </span>
                  {/* Their role when it is a special one, else the address that tells namesakes apart. */}
                  {detail && <span className="text-chat-label truncate text-[11px]">{detail}</span>}
                </span>
              </ChatUserCard>
            </li>
          );
        })}
      </ul>
    </section>
  );
}
