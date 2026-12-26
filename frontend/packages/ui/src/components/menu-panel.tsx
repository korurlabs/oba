/**
 * The look of the header's panels (the account menu and its submenus, the
 * notifications, the organization selector) as Tailwind class lists. The app
 * menu beside them (see AppSwitcher) draws its surface from here too, so all
 * of them read as one family: a plain surface with a soft border and shadow,
 * rows that take a light blue tint, and quiet dividers between groups only.
 *
 * Every class name is written out whole, never assembled from parts, because
 * Tailwind finds classes by scanning source text, and this folder is one every
 * app's `@source` already scans. A constant may include another whole constant.
 * The colours are the sky stylesheet's app menu
 * tokens, which hold a light and a dark value and keep every text at 4.5:1 or
 * more, also on the tint of a row.
 *
 * Compose them with `cn`, so a later constant or a caller's own classes
 * replace a conflicting utility of the element's base classes (corner radius,
 * fill, text colour).
 */

/**
 * The panel surface. An open panel takes the focus itself until a row does; the
 * page's focus ring around the whole panel would say nothing, so it has none.
 */
export const MENU_PANEL =
  "rounded-[8px] border border-app-menu-border bg-popover text-app-menu-foreground shadow-(--app-menu-shadow) focus-visible:ring-0 focus-visible:ring-offset-0";

/** The room between the edge of a menu's panel and its rows. */
export const MENU_PANEL_PADDING = "p-1.5";

/** The title of a panel, such as "Notifications". */
export const MENU_HEADING =
  "px-3 text-[15px] leading-[22px] font-semibold tracking-normal text-inherit";

/** Secondary text. The theme's own muted colour is too light on the tint of a row. */
export const MENU_MUTED = "text-app-menu-muted";

/** The colour of icons and marks. */
export const MENU_ACCENT = "text-app-menu-link";

/**
 * The outline of the keyboard focus on a row. It is drawn inside the row, because
 * a scrolling list cuts off anything outside it. A menu also focuses the row
 * under the pointer, where the tint is enough, so that row gets no outline.
 */
export const MENU_ROW_FOCUS =
  "focus-visible:ring-0 focus-visible:ring-offset-0 [&:focus-visible:not(:hover)]:outline-2 [&:focus-visible:not(:hover)]:-outline-offset-2 [&:focus-visible:not(:hover)]:outline-solid [&:focus-visible:not(:hover)]:outline-app-mark";

/**
 * A row of a panel. It wraps a long label instead of cutting it, and keeps the
 * panel's text colour when highlighted.
 */
export const MENU_ROW = `min-h-10 gap-3 rounded-[6px] px-3 py-2.5 text-sm font-medium leading-snug whitespace-normal break-words focus:text-inherit transition-[background-color] duration-150 motion-reduce:transition-none max-md:min-h-11 ${MENU_ROW_FOCUS}`;

/**
 * The tint of the row under the pointer or with the focus. Tailwind's `hover:`
 * applies only where the device can hover, so a tap on a touch screen leaves
 * no second tinted row behind.
 */
export const MENU_ROW_HIGHLIGHT = "focus:bg-app-menu-hover hover:bg-app-menu-hover";

/**
 * The chosen row (`data-state="checked"`, as a menu sets it on the chosen
 * item) of a menu that draws a check mark at the row's end: a deeper tint and a
 * heavier weight beside that mark, so it never depends on colour alone.
 */
export const MENU_ROW_CHOSEN =
  "data-[state=checked]:bg-app-menu-current data-[state=checked]:font-semibold";

/**
 * A submenu's row while its submenu is open keeps the highlight tint and the
 * panel's text colour, instead of the theme's accent fill.
 */
export const MENU_ROW_OPEN = "data-[state=open]:bg-app-menu-hover data-[state=open]:text-inherit";

/** Hides the check or radio indicator a menu item draws first; the check mark at the row's end replaces it. */
export const MENU_ROW_NO_INDICATOR = "[&>span:first-child]:hidden";

/** The separator between two groups of rows. */
export const MENU_DIVIDER = "mx-0 my-1.5 h-px bg-border";
