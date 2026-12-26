/**
 * What the server knows of a viewer's menu before the page is drawn: whether
 * it is collapsed and how wide it is. Both live in cookies, because the server
 * cannot read the browser's own storage, and a page drawn with another width
 * than the viewer's would jump sideways once the browser corrects it.
 *
 * This module has no "use client", so a server layout can call it.
 */

/** Holds "false" while the viewer keeps the menu collapsed. */
export const MENU_STATE_COOKIE = "sidebar_state";
/** Holds the width in px the viewer dragged the menu to; every app has its own host, so its own value. */
export const MENU_WIDTH_COOKIE = "sidebar_width";

/** A year, as long as the browser may keep a cookie; every visit renews both. */
const MENU_COOKIE_MAX_AGE = 60 * 60 * 24 * 365;

/** How the menu stands beside the page: attached to the window's edge, or floating on the page ground. */
export type SkyMenuVariant = "sidebar" | "floating";

/** Narrowest expanded menu. */
export const SIDEBAR_WIDTH_MIN_PX = 224;
/** Widest menu a viewer can drag to. */
export const SIDEBAR_WIDTH_MAX_PX = 480;
/** Width a viewer gets before choosing one. */
export const SIDEBAR_WIDTH_DEFAULT_PX = 248;
/** Narrowest floating menu: 224px at the 92% the floating panel is drawn at. */
export const FLOATING_WIDTH_MIN_PX = 206;
/** Width a floating menu starts with: 256px at the same 92%. */
export const FLOATING_WIDTH_DEFAULT_PX = 236;

export function clampSidebarWidth(width: number, minWidth: number = SIDEBAR_WIDTH_MIN_PX): number {
  return Math.min(SIDEBAR_WIDTH_MAX_PX, Math.max(minWidth, Math.round(width)));
}

/** A remembered width within the limits, or null when nothing usable is stored. */
export function parseSidebarWidth(
  stored: string | null | undefined,
  minWidth?: number
): number | null {
  if (!stored || stored.trim() === "") return null;
  const parsed = Number(stored);
  return Number.isFinite(parsed) ? clampSidebarWidth(parsed, minWidth) : null;
}

export type SkyMenuState = {
  /** Whether the menu shows its texts, not only its icons. */
  open: boolean;
  /** The remembered width in px; null while the viewer chose none. */
  width: number | null;
};

/** Reads the menu's state from the request's cookies, as `cookies()` of `next/headers` gives them. */
export function readSkyMenuState(cookies: {
  get: (name: string) => { value: string } | undefined;
}): SkyMenuState {
  return {
    open: cookies.get(MENU_STATE_COOKIE)?.value !== "false",
    // The lower of the two limits; the menu that takes the width holds it at its own.
    width: parseSidebarWidth(cookies.get(MENU_WIDTH_COOKIE)?.value, FLOATING_WIDTH_MIN_PX),
  };
}

/** Tells the server whether the menu shows its texts, so the next page is drawn that way. */
export function writeMenuStateCookie(open: boolean): void {
  document.cookie = `${MENU_STATE_COOKIE}=${open}; path=/; max-age=${MENU_COOKIE_MAX_AGE}; samesite=lax`;
}

/** Keeps a collapsed menu collapsed for another year. An expanded menu is the default and needs no cookie. */
export function renewMenuStateCookie(): void {
  if (document.cookie.split("; ").includes(`${MENU_STATE_COOKIE}=false`)) {
    writeMenuStateCookie(false);
  }
}

/** Tells the server the width, so the next page is drawn with it. */
export function writeWidthCookie(width: number): void {
  document.cookie = `${MENU_WIDTH_COOKIE}=${width}; path=/; max-age=${MENU_COOKIE_MAX_AGE}; samesite=lax`;
}
