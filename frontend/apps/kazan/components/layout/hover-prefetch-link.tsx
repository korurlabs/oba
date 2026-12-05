"use client";

import {
  useRef,
  type ComponentProps,
  type FocusEvent,
  type MouseEvent,
  type TouchEvent,
} from "react";
import { Link, useRouter } from "@oba/shared/libs/i18n/navigation";

type HoverPrefetchLinkProps = Omit<ComponentProps<typeof Link>, "prefetch" | "href"> & {
  href: string;
};

/**
 * A link that prefetches its page only once the pointer or focus reaches it,
 * not while it is merely on screen. The sidebar lists every board, and the
 * prefetch of a board page runs the board layout on the server (the board
 * read by slug and the access check), so a viewport prefetch cost one server
 * round per board on every page.
 */
export function HoverPrefetchLink({
  href,
  onMouseEnter,
  onFocus,
  onTouchStart,
  ...props
}: HoverPrefetchLinkProps) {
  const router = useRouter();
  const prefetched = useRef<string | null>(null);

  const prefetch = () => {
    if (prefetched.current === href) return;
    prefetched.current = href;
    router.prefetch(href);
  };

  return (
    <Link
      {...props}
      href={href}
      prefetch={false}
      onMouseEnter={(event: MouseEvent<HTMLAnchorElement>) => {
        prefetch();
        onMouseEnter?.(event);
      }}
      onFocus={(event: FocusEvent<HTMLAnchorElement>) => {
        prefetch();
        onFocus?.(event);
      }}
      onTouchStart={(event: TouchEvent<HTMLAnchorElement>) => {
        prefetch();
        onTouchStart?.(event);
      }}
    />
  );
}
