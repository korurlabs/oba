import type { ComponentType, SVGProps } from "react";
import { cn } from "@oba/ui/lib/utils";

/**
 * Props of a mark: any SVG attribute except the view box, which the artwork
 * fixes. A mark is decorative (`aria-hidden`) unless the caller names it.
 */
export type AppMarkProps = Omit<SVGProps<SVGSVGElement>, "viewBox">;

/** An app's mark, shown in the header logo, app menu and app settings cards. */
export type AppMark = ComponentType<AppMarkProps>;

/** Attributes of a mark's main shape: a faint fill of the line colour, so it reads as a solid. */
export const MARK_BODY = { fill: "currentColor", fillOpacity: 0.14 } as const;

/**
 * Attributes of a mark's accent: a deeper shade of the same colour, which gives
 * the silhouette depth and draws the eye to the part that names the app.
 */
export const MARK_ACCENT = { fill: "currentColor", fillOpacity: 0.5 } as const;

/**
 * The frame every mark is drawn in: a 24-unit square with round lines of one
 * weight. The lines take the text colour, by default the theme's `app-mark`
 * blue; a `text-*` class of the caller replaces it in light and dark mode.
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
      className={cn("text-app-mark", className)}
      {...props}
    >
      {children}
    </svg>
  );
}
