/**
 * The "ops grid" look of the Korur website's panels (its language picker and
 * menu sheets) as Tailwind class lists, so an Oba control that should read as
 * part of the same family (the header's organization selector, account
 * menu and notification bell, a tree row's "+" action) draws it from one
 * place. The app menu beside them has a look of its own (see AppSwitcher).
 *
 * Each constant is a complete class list, never built from parts: Tailwind
 * finds classes by scanning source text, and this folder is one every sky
 * app's `@source` already scans. The `dark:` values only apply where an app
 * sets the `.dark` class (Kazan); the sky apps have no dark theme.
 *
 * Compose them with `cn`, so a later constant or a caller's own classes
 * replace a conflicting utility of the element's base classes (corner radius,
 * fill, text colour).
 */

/**
 * The panel surface: square corners, the deep blue rule, the pale ops fill
 * under a 16px grid, and the ink text colour.
 */
export const OPS_GRID_SURFACE =
  "rounded-none border border-[#1a64b8] bg-[#f6fbff] bg-[linear-gradient(rgb(47_143_233/0.08)_1px,transparent_1px),linear-gradient(90deg,rgb(47_143_233/0.08)_1px,transparent_1px)] bg-size-[16px_16px] bg-position-[-1px_-1px] text-[#0b2a47] dark:border-[#7abeff] dark:bg-[#132436] dark:bg-[linear-gradient(rgb(122_190_255/0.035)_1px,transparent_1px),linear-gradient(90deg,rgb(122_190_255/0.035)_1px,transparent_1px)] dark:text-[#e6f0fa]";

/**
 * The azure tint of a highlighted element: keyboard focus, and pointer hover.
 * Tailwind's `hover:` applies only where the device can hover, so a tap on a
 * touch screen leaves no second tinted row behind, as on the website.
 */
export const OPS_GRID_HIGHLIGHT = "focus:bg-[rgb(47_143_233/0.08)] hover:bg-[rgb(47_143_233/0.08)]";

/**
 * The accent colour of icons and marks on the surface. Written as a literal
 * because no theme token holds it in both Kazan and the sky apps.
 */
export const OPS_GRID_ACCENT = "text-[#1a64b8] dark:text-[#7abeff]";

/** The drop shadow under a floating panel (a menu, a popover). */
export const OPS_GRID_SHADOW =
  "shadow-[0_18px_48px_-12px_rgb(11_42_71/0.35)] dark:shadow-[0_18px_48px_-12px_rgb(0_0_0/0.7)]";

/** The group heading of a panel, such as "Your organizations". */
export const OPS_GRID_HEADING =
  "mt-2 mb-1 px-3 py-0 font-mono text-[9.5px] uppercase tracking-[0.14em] text-muted-foreground";

/**
 * A row of a panel. It wraps a long label instead of cutting it, and keeps
 * the ink colour when highlighted, so the tint alone marks the focus.
 */
export const OPS_GRID_ROW =
  "min-h-11 gap-3 rounded-none px-3 py-2.5 text-[15px] font-medium leading-snug whitespace-normal break-words focus:text-inherit transition-colors duration-150 motion-reduce:transition-none";

/**
 * The hairline that parts two rows. It sets the colour of every side, so an
 * element that also needs a vertical rule adds only `border-e`.
 */
export const OPS_GRID_HAIRLINE =
  "border-b border-[rgb(47_143_233/0.22)] dark:border-[rgb(122_190_255/0.14)]";

/**
 * The current row (`data-state="checked"`, as a menu sets it on the chosen
 * item): a deeper tint, the accent colour, a heavier weight and a rail on the
 * start edge, so it never depends on colour alone. The element must be
 * positioned (`relative`) for the rail.
 */
export const OPS_GRID_CURRENT =
  "data-[state=checked]:bg-[rgb(26_100_184/0.10)] data-[state=checked]:font-semibold data-[state=checked]:text-[#1a64b8] dark:data-[state=checked]:text-[#7abeff] data-[state=checked]:before:absolute data-[state=checked]:before:inset-y-1.5 data-[state=checked]:before:start-0 data-[state=checked]:before:w-0.5 data-[state=checked]:before:bg-[#1a64b8] dark:data-[state=checked]:before:bg-[#7abeff]";

/**
 * The chosen row of a menu that draws a check mark at the row's end: a deeper
 * tint and a heavier weight beside that mark, and no line at the edge.
 */
export const OPS_GRID_CHOSEN =
  "data-[state=checked]:bg-[rgb(26_100_184/0.10)] data-[state=checked]:font-semibold";

/**
 * A submenu trigger whose submenu is open keeps the highlight tint and the
 * ink colour, instead of the theme's accent fill.
 */
export const OPS_GRID_OPEN =
  "data-[state=open]:bg-[rgb(47_143_233/0.08)] data-[state=open]:text-inherit";

/** Hides the check or radio indicator a menu item draws first; the current-row mark replaces it. */
export const OPS_GRID_NO_INDICATOR = "[&>span:first-child]:hidden";
