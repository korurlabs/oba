"use client";

import type { ReactNode } from "react";
import { ChevronDown } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";
import { DropdownMenu, DropdownMenuContent, DropdownMenuTrigger } from "@oba/ui/sky/dropdown-menu";

interface ChatColumnHeaderProps {
  title: string;
  /** The small line under the title, such as how many people are online. */
  meta: ReactNode;
  /** The items of the menu the header opens; none for a reader with nothing to choose. */
  menu?: ReactNode;
  /** Names the menu for a screen reader; given with `menu`. */
  menuLabel?: string;
}

/** The top of the channel column: the name of what it lists, one line about it and its menu. */
export function ChatColumnHeader({ title, meta, menu, menuLabel }: ChatColumnHeaderProps) {
  const box = "relative flex h-[52px] w-full shrink-0 flex-col justify-center gap-1 px-3.5 text-left";
  const content = (
    <>
      <span className="flex w-full items-center gap-2">
        <span title={title} className="text-chat-foreground min-w-0 flex-1 truncate text-sm leading-[1.2] font-semibold tracking-[0.01em]">
          {title}
        </span>
        {menu && <ChevronDown className="text-chat-muted size-3.5 shrink-0" />}
      </span>
      <span className="text-chat-label flex h-3 items-center gap-1.5 truncate font-mono text-[9.5px] leading-3 tracking-[0.14em] uppercase">
        {meta}
      </span>
      <span aria-hidden className="bg-chat-hairline absolute inset-x-0 bottom-0 h-px" />
    </>
  );

  if (!menu) return <div className={box}>{content}</div>;
  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <button type="button" aria-label={menuLabel} className={cn(box, "hover:bg-chat-hover cursor-pointer focus-visible:ring-inset")}>
          {content}
        </button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="start" className="w-52">
        {menu}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
