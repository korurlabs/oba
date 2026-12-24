import type { SyntheticEvent } from "react";
import type { DraggableSyntheticListeners } from "@dnd-kit/core";

/**
 * Keeps a row's drag listeners to presses made inside the row's own DOM.
 * React passes events from a portal (the row's menu, its rename, move and
 * delete dialogs) up to the row although the portal sits on the body, so
 * without this a text selection in a dialog would drag the row behind it.
 * The portal's DOM is not inside the row, which is what the check relies on.
 */
export function ownDomDragListeners(
  listeners: DraggableSyntheticListeners
): DraggableSyntheticListeners {
  if (listeners === undefined) return undefined;
  const guarded: Record<string, (event: SyntheticEvent) => void> = {};
  for (const [name, listener] of Object.entries(listeners)) {
    guarded[name] = (event: SyntheticEvent) => {
      if (event.currentTarget.contains(event.target as Node)) listener(event);
    };
  }
  return guarded;
}
