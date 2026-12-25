"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { useRouter } from "@oba/shared/libs/i18n/navigation";
import { FolderPlus, Plus, Settings } from "lucide-react";
import { DropdownMenuItem } from "@oba/ui/sky/dropdown-menu";
import { useChatSpaceMembers } from "../hooks/use-chat-spaces";
import { chatChannelPath } from "../lib/chat-route";
import type { ChatSpaceResponse } from "../schemas";
import { ChatChannelDialog, useCanManageChatChannels } from "./chat-channel-dialog";
import { ChatColumnHeader } from "./chat-column-header";
import { ChatSpaceDialog } from "./chat-space-dialog";
import { ChatSpaceGroupDialog } from "./chat-space-group-dialog";

/**
 * The top of a space's channel column: its name, how many of its people are
 * online and how many read it. OWNER and ADMIN open the space menu from it
 * (settings, a new channel, a new group); everyone else sees the text only.
 */
export function ChatSpaceHeader({ space }: { space: ChatSpaceResponse }) {
  const t = useTranslations("chat.spaces");
  const canManage = useCanManageChatChannels();
  const router = useRouter();
  const [dialog, setDialog] = useState<"space" | "channel" | "group" | null>(null);
  // Left out until the people are known; presence signals keep the count current.
  const online = useChatSpaceMembers(space.id, true).data?.filter((member) => member.online).length;
  const members = t("members", { count: space.memberCount });

  return (
    <>
      <ChatColumnHeader
        title={space.name}
        meta={
          online === undefined ? (
            members
          ) : (
            <>
              <span aria-hidden className="bg-chat-online shadow-chat-online size-[5px] shrink-0 rounded-full" />
              {t("onlineMembers", { online, members })}
            </>
          )
        }
        menuLabel={t("menu", { name: space.name })}
        menu={
          canManage && (
            <>
              <DropdownMenuItem onSelect={() => setDialog("space")}>
                <Settings className="size-3.5" />
                {t("settings")}
              </DropdownMenuItem>
              <DropdownMenuItem onSelect={() => setDialog("channel")}>
                <Plus className="size-3.5" />
                {t("createChannel")}
              </DropdownMenuItem>
              <DropdownMenuItem onSelect={() => setDialog("group")}>
                <FolderPlus className="size-3.5" />
                {t("createGroup")}
              </DropdownMenuItem>
            </>
          )
        }
      />
      <ChatSpaceDialog open={dialog === "space"} onOpenChange={(open) => !open && setDialog(null)} space={space} />
      <ChatChannelDialog
        open={dialog === "channel"}
        onOpenChange={(open) => !open && setDialog(null)}
        spaceId={space.id}
        onCreated={(channel) => router.push(chatChannelPath(channel))}
      />
      <ChatSpaceGroupDialog spaceId={dialog === "group" ? space.id : null} onClose={() => setDialog(null)} />
    </>
  );
}
