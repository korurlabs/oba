import type { ReactNode } from "react";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { cn } from "@/lib/utils";

/** The row of the left panel that holds a link: its hover, and its look while its page is in view. */
export function panelRowClass(active: boolean): string {
  return cn(
    "relative flex w-full items-center rounded-md transition-colors motion-reduce:transition-none",
    active ? "bg-selected text-strong corner-marks font-semibold" : "text-body hover:bg-accent"
  );
}

/** A link of the left panel with its icon; the page in view is marked and named as current. */
export function PanelLink({
  href,
  icon,
  active,
  onNavigate,
  children,
}: {
  href: string;
  icon: ReactNode;
  active: boolean;
  /** Runs on a click, such as closing the panel where it covers the page. */
  onNavigate: () => void;
  children: ReactNode;
}) {
  return (
    <Link
      href={href}
      aria-current={active ? "page" : undefined}
      onClick={onNavigate}
      className={cn(
        panelRowClass(active),
        "min-h-[34px] gap-[11px] px-2.5 py-1 text-[13.5px] [&_svg]:size-4 [&_svg]:shrink-0 [&_svg]:stroke-[1.6]",
        active ? "[&_svg]:text-link" : "[&_svg]:text-muted-foreground"
      )}
    >
      {icon}
      {children}
    </Link>
  );
}
