"use client";

import type { ComponentProps, ReactNode } from "react";
import { SkyTopBar } from "@oba/ui/sky/app-shell";
import { useSkyLabels } from "@oba/ui/sky/labels";
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from "@oba/ui/sky/sheet";
import { SidebarProvider, useSidebar } from "@oba/ui/sky/sidebar";

interface ChatFrameProps extends ComponentProps<typeof SkyTopBar> {
  /** The rail of spaces and the channel column. */
  menu: ReactNode;
  children: ReactNode;
}

/**
 * The frame of every Chat page: the top bar across the window and, edge to
 * edge below it, the menu at its fixed width and the page. The menu is no
 * floating panel and has no width to drag: a chat is read beside its channels
 * all day, so they take the full height and stay where they are. Below 768px
 * the menu is a sheet, which the button in the top bar opens.
 */
export function ChatFrame({ menu, children, ...topBar }: ChatFrameProps) {
  return (
    <SidebarProvider>
      <div className="bg-chat-main text-chat-foreground flex h-svh w-full flex-col overflow-hidden tracking-normal">
        <div className="[&>header]:bg-chat-page contents [&>header]:gap-2.5 [&>header]:px-4 [&>header]:backdrop-blur-none">
          <SkyTopBar {...topBar} />
        </div>
        <div className="flex min-h-0 flex-1">
          <ChatFrameMenu>{menu}</ChatFrameMenu>
          <main className="flex min-w-0 flex-1 flex-col overflow-hidden">{children}</main>
        </div>
      </div>
    </SidebarProvider>
  );
}

function ChatFrameMenu({ children }: { children: ReactNode }) {
  const labels = useSkyLabels();
  const { isMobile, openMobile, setOpenMobile } = useSidebar();

  if (!isMobile) return <div className="hidden shrink-0 min-[768px]:flex">{children}</div>;

  return (
    <Sheet open={openMobile} onOpenChange={setOpenMobile}>
      <SheetContent
        side="left"
        showCloseButton={false}
        // The sheet itself takes the focus: on the first button its tooltip would cover the rows.
        onOpenAutoFocus={(event) => {
          event.preventDefault();
          if (event.currentTarget instanceof HTMLElement) event.currentTarget.focus();
        }}
        className="w-auto max-w-[calc(100vw-2rem)] flex-row gap-0 border-0 p-0 outline-none"
      >
        <SheetHeader className="sr-only">
          <SheetTitle>{labels.menu}</SheetTitle>
          <SheetDescription>{labels.menuDescription}</SheetDescription>
        </SheetHeader>
        {children}
      </SheetContent>
    </Sheet>
  );
}
