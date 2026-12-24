import type { ComponentType, SVGProps } from "react";
import { cn } from "@oba/ui/lib/utils";

/**
 * Props of a mark: any SVG attribute except the view box, which the artwork
 * fixes. A mark is decorative (`aria-hidden`) unless the caller names it.
 */
export type AppMarkProps = Omit<SVGProps<SVGSVGElement>, "viewBox">;

/** An app's mark: the icon beside its name in the header, the app menu and the login page. */
export type AppMark = ComponentType<AppMarkProps>;

/** Attributes of a mark's main shape: a faint fill of the line colour, so it reads as a solid. */
export const MARK_BODY = { fill: "currentColor", fillOpacity: 0.14 } as const;

/**
 * The frame every mark is drawn in: a 24-unit square with round lines of one
 * weight. The lines take the text colour, by default a Korur blue that keeps
 * at least 3:1 against the light and the dark surfaces; a `text-*` class of
 * the caller replaces it.
 */
export function AppMarkSvg({ className, children, ...props }: AppMarkProps) {
  return (
    <svg
      xmlns="http://www.w3.org/2000/svg"
      viewBox="0 0 24 24"
      width={24}
      height={24}
      fill="none"
      stroke="currentColor"
      strokeWidth={1.5}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      focusable="false"
      className={cn("text-[#1f7fd9] dark:text-[#4aa3ff]", className)}
      {...props}
    >
      {children}
    </svg>
  );
}
