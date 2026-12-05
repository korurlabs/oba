import type { VisibilityState } from "@tanstack/react-table";

/**
 * Columns of the ticket tables that a layout shows only once the user turns
 * them on. A layout saved before a column existed does not name it, and the
 * table would show every column it does not name; these stay hidden there
 * too, so a new column never fills a table the user already arranged.
 */
export const TICKET_COLUMNS_HIDDEN_BY_DEFAULT: Readonly<VisibilityState> = {
  sprint: false,
  backlog: false,
  weight: false,
};

/**
 * The ticket tables that list several boards' tickets: where each ticket is
 * planned tells them apart, so Sprint and Backlog show there by default.
 */
export const CROSS_BOARD_TICKET_COLUMNS_HIDDEN_BY_DEFAULT: Readonly<VisibilityState> = {
  weight: false,
};

/**
 * A column layout's visibility, with each column it does not name hidden
 * when `hiddenByDefault` hides it.
 */
export function withTicketColumnDefaults(
  visibility: VisibilityState,
  hiddenByDefault: Readonly<VisibilityState> = TICKET_COLUMNS_HIDDEN_BY_DEFAULT
): VisibilityState {
  return { ...hiddenByDefault, ...visibility };
}

/**
 * A layout's visibility as the default of every ticket table stores it: a
 * column only hidden because the saving table hides it by default is left
 * out, so each table applies its own default to it. Otherwise a default saved
 * on a board would hide Sprint and Backlog on the cross-board tables too.
 */
export function withoutTicketColumnDefaults(
  visibility: VisibilityState,
  hiddenByDefault: Readonly<VisibilityState> = TICKET_COLUMNS_HIDDEN_BY_DEFAULT
): VisibilityState {
  return Object.fromEntries(
    Object.entries(visibility).filter(
      ([id, visible]) => !(id in hiddenByDefault && hiddenByDefault[id] === visible)
    )
  );
}
