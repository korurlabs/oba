"use client";

import type { MouseEvent, ReactNode } from "react";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { cn } from "@/lib/utils";

/** The look of a key that links to another compliance item's page. */
const ITEM_KEY_LINK_CLASS =
  "text-primary font-mono text-xs font-semibold underline-offset-2 hover:underline";

/**
 * Keeps a click on a link inside a clickable row or card to the link: the
 * row would otherwise open its own item over the linked one.
 */
export function stopRowClick(event: MouseEvent<HTMLAnchorElement>) {
  event.stopPropagation();
}

interface ItemLinkProps {
  href: string;
  children: ReactNode;
  /** The item's name, shown on hover when the link shows only the key. */
  title?: string;
  className?: string;
}

/** A compliance item's key as a link to its page, also inside a clickable row. */
export function ItemKeyLink({ href, children, title, className }: ItemLinkProps) {
  return (
    <Link
      href={href}
      title={title}
      onClick={stopRowClick}
      className={cn(ITEM_KEY_LINK_CLASS, className)}
    >
      {children}
    </Link>
  );
}

/**
 * A register row's title as a link to the item's page, so it opens in a new
 * tab or is copied like any link; the row's own click leads to the same page.
 */
export function ItemTitleLink({ href, children, className }: ItemLinkProps) {
  return (
    <Link
      href={href}
      onClick={stopRowClick}
      className={cn(
        "text-foreground hover:text-primary text-sm font-medium underline-offset-2 hover:underline",
        className
      )}
    >
      {children}
    </Link>
  );
}
