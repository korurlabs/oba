"use client";

import type { LucideIcon } from "lucide-react";
import { useRef, useState, type FocusEvent, type ReactNode } from "react";
import {
  DropdownMenuSub,
  DropdownMenuSubContent,
  DropdownMenuSubTrigger,
} from "@oba/ui/components/dropdown-menu";
import {
  MENU_ACCENT,
  MENU_MUTED,
  MENU_PANEL,
  MENU_PANEL_PADDING,
  MENU_ROW,
  MENU_ROW_HIGHLIGHT,
  MENU_ROW_OPEN,
} from "@oba/ui/components/menu-panel";
import { useIsMobile } from "@oba/ui/hooks/use-mobile";
import { cn } from "@oba/ui/lib/utils";

const TRIGGER = cn(MENU_ROW, MENU_ROW_HIGHLIGHT, MENU_ROW_OPEN, "cursor-pointer");
const PANEL = cn(MENU_PANEL, MENU_PANEL_PADDING);

/** From the row to the panel beside the menu, in pixels: the menu's own edge and a small gap. */
const GAP_BESIDE = 12;
/** Lifts the panel by its own edge, in pixels, so its first row is level with the row that opened it. */
const LEVEL_WITH_ROW = -7;

export interface MenuSubPanelProps {
  icon: LucideIcon;
  /** The text of the row. */
  label: string;
  /** The row's accessible name, where the text alone does not say what it is for. */
  accessibleName?: string;
  /** The current choice, shown at the row's end. */
  value?: string;
  /** Applied to the panel, such as its width beside the menu. */
  className?: string;
  children: ReactNode;
}

/**
 * A row of the account menu that opens a panel of choices. It renders no menu
 * of its own: it must be a child of a `DropdownMenuContent`.
 *
 * The panel opens beside the menu, level with its row. A phone has no room on
 * either side, so there it lies over the menu, below its row and as wide as it.
 * Opened with the keyboard, the focus lands on the chosen item, not the first;
 * Escape goes back to the row.
 */
export function MenuSubPanel({
  icon: Icon,
  label,
  accessibleName,
  value,
  className,
  children,
}: MenuSubPanelProps) {
  const isMobile = useIsMobile();
  const triggerRef = useRef<HTMLDivElement>(null);
  const [isOpen, setIsOpen] = useState(false);
  // Measured on opening, because a long label wraps and makes its row higher.
  const [row, setRow] = useState({ width: 0, height: 0 });

  const handleOpenChange = (open: boolean) => {
    if (open && triggerRef.current) {
      const { offsetWidth: width, offsetHeight: height } = triggerRef.current;
      setRow({ width, height });
    }
    setIsOpen(open);
  };

  const focusChosenItem = (event: FocusEvent<HTMLDivElement>) => {
    // Only the keyboard moves the focus from the row to the panel itself.
    if (event.target !== event.currentTarget || event.relatedTarget !== triggerRef.current) return;
    const chosen = event.currentTarget.querySelector<HTMLElement>(
      '[aria-checked="true"]:not([data-disabled])'
    );
    if (!chosen) return;
    // Keeps the menu from moving the focus on to its first item.
    event.preventDefault();
    chosen.focus();
  };

  const closeThisLevel = (event: KeyboardEvent) => {
    // Escape would close the whole menu otherwise.
    event.preventDefault();
    setIsOpen(false);
    triggerRef.current?.focus();
  };

  return (
    <DropdownMenuSub open={isOpen} onOpenChange={handleOpenChange}>
      <DropdownMenuSubTrigger ref={triggerRef} aria-label={accessibleName} className={TRIGGER}>
        <Icon className={cn("size-4", MENU_ACCENT)} aria-hidden />
        <span className="min-w-0 flex-1">{label}</span>
        {value && <span className={cn(MENU_MUTED, "text-xs font-normal")}>{value}</span>}
      </DropdownMenuSubTrigger>
      <DropdownMenuSubContent
        // Keeps the panel off the window's edge, as the menu it belongs to.
        collisionPadding={16}
        sideOffset={isMobile ? -row.width : GAP_BESIDE}
        alignOffset={isMobile ? row.height : LEVEL_WITH_ROW}
        style={isMobile ? { width: row.width } : undefined}
        onFocus={focusChosenItem}
        onEscapeKeyDown={closeThisLevel}
        className={cn(PANEL, className)}
      >
        {children}
      </DropdownMenuSubContent>
    </DropdownMenuSub>
  );
}
