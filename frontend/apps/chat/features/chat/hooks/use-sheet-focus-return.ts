"use client";

import { useRef } from "react";
import { CHAT_PANEL_BUTTON_ATTRIBUTE } from "../components/chat-pane-header";

/** The header button of the panel that is open; one panel is open at a time. */
export const OPEN_PANEL_BUTTON = `[${CHAT_PANEL_BUTTON_ATTRIBUTE}][aria-pressed="true"]`;

/**
 * Gives the focus back when a sheet closes that no `SheetTrigger` opened. The
 * sheet itself returns it to its trigger only, so without one a keyboard or
 * screen reader user would start again at the top of the page.
 */
export function useSheetFocusReturn() {
  const openerRef = useRef<Element | null>(null);

  // Runs before the sheet takes the focus. A header button is found by its
  // state, because not every browser focuses a button that is pressed.
  const rememberOpener = () => {
    openerRef.current = document.querySelector(OPEN_PANEL_BUTTON) ?? document.activeElement;
  };
  const returnFocus = (event: Event) => {
    event.preventDefault();
    // What was picked in the sheet may have opened another one, which holds the focus now.
    if (document.activeElement && document.activeElement !== document.body) return;
    const opener = openerRef.current;
    const target =
      opener?.isConnected && opener !== document.body
        ? opener
        : document.querySelector(`[${CHAT_PANEL_BUTTON_ATTRIBUTE}]`);
    // The list keeps its place: it may be on its way to a picked message.
    if (target instanceof HTMLElement) target.focus({ preventScroll: true });
  };
  return { rememberOpener, returnFocus };
}
