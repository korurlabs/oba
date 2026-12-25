"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { useRouter } from "@oba/shared/libs/i18n/navigation";
import { ChevronDown, FolderPlus, Plus, Settings } from "lucide-react";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@oba/ui/sky/dropdown-menu";
import { chatChannelPath } from "../lib/chat-route";
import type { ChatSpaceResponse } from "../schemas";
import { ChatChannelDialog, useCanManageChatChannels } from "./chat-channel-dialog";
import { ChatSpaceDialog } from "./chat-space-dialog";
import { ChatSpaceGroupDialog } from "./chat-space-group-dialog";

/**
 * The top of the channel column: the space's name and how many people read
 * it. OWNER and ADMIN open the space menu from it (settings, a new channel,
 * a new group) and a new channel beside it; everyone else sees the name only.
 */
export function ChatSpaceHeader({ space }: { space: ChatSpaceResponse }) {
  const t = useTranslations("chat.spaces");
  const canManage = useCanManageChatChannels();
  const router = useRouter();
  const [dialog, setDialog] = useState<"space" | "channel" | "group" | null>(null);

  const title = (
    <span className="min-w-0 flex-1 text-left">
      <span className="text-foreground line-clamp-2 text-sm font-semibold break-words">{space.name}</span>
      <span className="text-muted-foreground block truncate font-mono text-[11px]">
        {t("members", { count: space.memberCount })}
      </span>
    </span>
  );

  if (!canManage) {
    return <div className="border-border flex min-h-12 items-center border-b border-dashed px-2 py-1">{title}</div>;
  }

  return (
    <div className="border-border flex min-h-12 items-center gap-1 border-b border-dashed">
      <DropdownMenu>
        <DropdownMenuTrigger asChild>
          <button
            type="button"
            aria-label={t("menu", { name: space.name })}
            className="hover:bg-sidebar-accent flex min-h-11 min-w-0 flex-1 items-center gap-1 rounded-md px-2 py-1"
          >
            {title}
            <ChevronDown className="text-muted-foreground size-4 shrink-0" />
          </button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="start" className="w-52">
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
        </DropdownMenuContent>
      </DropdownMenu>
      <button
        type="button"
        aria-label={t("newChannel")}
        title={t("newChannel")}
        onClick={() => setDialog("channel")}
        className="text-muted-foreground hover:bg-sidebar-accent hover:text-foreground flex size-8 shrink-0 items-center justify-center rounded-md"
      >
        <Plus className="size-4" />
      </button>
      <ChatSpaceDialog open={dialog === "space"} onOpenChange={(open) => !open && setDialog(null)} space={space} />
      <ChatChannelDialog
        open={dialog === "channel"}
        onOpenChange={(open) => !open && setDialog(null)}
        spaceId={space.id}
        onCreated={(channel) => router.push(chatChannelPath(channel))}
      />
      <ChatSpaceGroupDialog spaceId={dialog === "group" ? space.id : null} onClose={() => setDialog(null)} />
    </div>
  );
}
