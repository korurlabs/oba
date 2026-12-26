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

/** Narrowest expanded menu: 224px at the 92% the menu panel is drawn at. */
export const SIDEBAR_WIDTH_MIN_PX = 206;
/** Widest menu a viewer can drag to. */
export const SIDEBAR_WIDTH_MAX_PX = 480;
/** Width a viewer gets before choosing one: 256px at the same 92%. */
export const SIDEBAR_WIDTH_DEFAULT_PX = 236;

export function clampSidebarWidth(width: number): number {
  return Math.min(SIDEBAR_WIDTH_MAX_PX, Math.max(SIDEBAR_WIDTH_MIN_PX, Math.round(width)));
}

/** A remembered width within the limits, or null when nothing usable is stored. */
export function parseSidebarWidth(stored: string | null | undefined): number | null {
  if (!stored || stored.trim() === "") return null;
  const parsed = Number(stored);
  return Number.isFinite(parsed) ? clampSidebarWidth(parsed) : null;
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
    width: parseSidebarWidth(cookies.get(MENU_WIDTH_COOKIE)?.value),
  };
}
