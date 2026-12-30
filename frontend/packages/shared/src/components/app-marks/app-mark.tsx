import type { ComponentType, SVGProps } from "react";
import { cn } from "@oba/ui/lib/utils";

/**
 * Props of a mark: any SVG attribute except the view box, which the artwork
 * fixes. A mark is decorative (`aria-hidden`) unless the caller names it.
 */
export type AppMarkProps = Omit<SVGProps<SVGSVGElement>, "viewBox">;

/** An app's mark, shown in the header logo, app menu and app settings cards. */
export type AppMark = ComponentType<AppMarkProps>;

/**
 * The two tones beside the mark colour itself, mixed from it so that a mark
 * stays one hue in light and dark mode and in any colour a caller gives it.
 * The favicons repeat them as fixed colours, as a browser tab has no theme.
 */
export const MARK_TONES = {
  /** A light tint: details on the solid shape, such as lines on a page. */
  light: "color-mix(in srgb, currentColor 45%, white)",
  /** A deeper shade: the plane that lies in front or names the app, for depth. */
  deep: "color-mix(in srgb, currentColor 68%, black)",
} as const;

/** Attributes of a plane in the light tint. */
export const MARK_LIGHT = { style: { fill: MARK_TONES.light } } as const;

/** Attributes of a plane in the deeper shade. */
export const MARK_DEEP = { style: { fill: MARK_TONES.deep } } as const;

/**
 * The frame every mark is drawn in: a 24-unit square of filled planes, the
 * main ones in the text colour, by default the theme's `app-mark` blue; a
 * `text-*` class of the caller replaces it in light and dark mode.
 */
export function AppMarkSvg({ className, children, ...props }: AppMarkProps) {
  return (
    <svg
      xmlns="http://www.w3.org/2000/svg"
      viewBox="0 0 24 24"
      width={24}
      height={24}
      fill="currentColor"
      aria-hidden="true"
      focusable="false"
      className={cn("text-app-mark", className)}
      {...props}
    >
      {children}
    </svg>
  );
}
