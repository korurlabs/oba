"use client";

import { useTranslations } from "next-intl";
import { ChevronDown, FolderPlus, Plus, Settings } from "lucide-react";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@oba/ui/sky/dropdown-menu";
import type { ChatSpaceResponse } from "../schemas";
import { useCanManageChatChannels } from "./chat-channel-dialog";

/**
 * The top of the channel column: the space's name and how many people read
 * it. OWNER and ADMIN open the space menu from it; everyone else sees the
 * name only.
 */
export function ChatSpaceHeader({ space }: { space: ChatSpaceResponse }) {
  const t = useTranslations("chat.spaces");
  const canManage = useCanManageChatChannels();

  const title = (
    <span className="min-w-0 flex-1 text-left">
      <span className="text-foreground block truncate text-sm font-semibold">{space.name}</span>
      <span className="text-muted-foreground block truncate font-mono text-[11px]">
        {t("members", { count: space.memberCount })}
      </span>
    </span>
  );

  if (!canManage) {
    return <div className="border-border flex h-12 items-center border-b border-dashed px-2">{title}</div>;
  }

  // The dialogs behind these entries are not built yet, so the entries stay disabled.
  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <button
          type="button"
          aria-label={t("menu", { name: space.name })}
          className="border-border hover:bg-sidebar-accent flex h-12 w-full items-center gap-2 rounded-md border-b border-dashed px-2"
        >
          {title}
          <ChevronDown className="text-muted-foreground size-4 shrink-0" />
        </button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="start" className="w-52">
        <DropdownMenuItem disabled>
          <Settings className="size-3.5" />
          {t("settings")}
        </DropdownMenuItem>
        <DropdownMenuItem disabled>
          <Plus className="size-3.5" />
          {t("createChannel")}
        </DropdownMenuItem>
        <DropdownMenuItem disabled>
          <FolderPlus className="size-3.5" />
          {t("createGroup")}
        </DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
