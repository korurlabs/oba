"use client";

import { useState } from "react";
import { useParams } from "next/navigation";
import { useTranslations } from "next-intl";
import { ChevronRight, Plus, SquareKanban } from "lucide-react";
import {
  Collapsible,
  CollapsibleContent,
  CollapsibleTrigger,
} from "@oba/ui/components/collapsible";
import {
  SidebarMenuAction,
  SidebarMenuButton,
  SidebarMenuItem,
} from "@oba/ui/sky/sidebar";
import { cn } from "@oba/ui/lib/utils";
import { CreateBoardDialog } from "@/features/boards/components/create-board-dialog";
import { useSidebarSectionOpen } from "@/hooks/use-sidebar-section-open";
import { SidebarBoardTree } from "./sidebar-board-tree";
import { useSidebarContext } from "./sidebar-context";
import { isKazanShut, useKazanAccess } from "./use-kazan-access";

const BOARDS_OPEN_STORAGE_KEY = "kazan-sidebar-boards-open";

/**
 * The "Boards" row with the board tree under it. The row and its chevron
 * open and close the tree; the row does not navigate, because a board is
 * opened from the tree. "+" creates a board, with a parent
 * to choose. The section starts open, and the reader's choice is remembered
 * in this browser.
 *
 * The tree scrolls with the rest of the menu, whose foot (Settings) stays in
 * view. The collapsed rail has no room for board names, so there the row is
 * one icon, marked while a board is open; a click widens the menu with the
 * tree open. "+" and the chevron are hidden there.
 *
 * Without an organization, or while Kazan is closed in it, the boards are
 * never loaded, so neither the tree nor "+" shows: a board created there would
 * be refused.
 */
export function BoardsNavItem() {
  const t = useTranslations("sidebar");
  const [open, setOpen] = useSidebarSectionOpen(BOARDS_OPEN_STORAGE_KEY);
  const [createDialogOpen, setCreateDialogOpen] = useState(false);
  const kazanClosed = isKazanShut(useKazanAccess());
  const label = t("boards");
  const { state, expandMenu } = useSidebarContext();
  const collapsed = state === "collapsed";
  const isBoardOpen = useParams().boardSlug !== undefined;

  const changeOpen = (next: boolean) => {
    if (collapsed) expandMenu();
    setOpen(collapsed || next);
  };

  return (
    <>
      <Collapsible asChild open={open && !collapsed} onOpenChange={changeOpen}>
        <SidebarMenuItem>
          <CollapsibleTrigger asChild>
            <SidebarMenuButton
              tooltip={label}
              isActive={collapsed && isBoardOpen}
              data-child-active={isBoardOpen}
              className="cursor-pointer"
            >
              <SquareKanban />
              <span>{label}</span>
            </SidebarMenuButton>
          </CollapsibleTrigger>
          {!kazanClosed && (
            <SidebarMenuAction
              title={t("newBoard")}
              className="sky-menu-action-first cursor-pointer"
              onClick={() => setCreateDialogOpen(true)}
            >
              <Plus />
              <span className="sr-only">{t("newBoard")}</span>
            </SidebarMenuAction>
          )}
          <CollapsibleTrigger asChild>
            <SidebarMenuAction
              aria-label={t(open ? "hideBoards" : "showBoards")}
              className="cursor-pointer"
            >
              <ChevronRight className={cn(open && "rotate-90")} />
            </SidebarMenuAction>
          </CollapsibleTrigger>
          <CollapsibleContent>{!kazanClosed && <SidebarBoardTree />}</CollapsibleContent>
        </SidebarMenuItem>
      </Collapsible>

      <CreateBoardDialog
        open={createDialogOpen}
        onOpenChange={setCreateDialogOpen}
        showParentSelector
      />
    </>
  );
}
