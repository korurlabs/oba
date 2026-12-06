"use client";

import { useSyncExternalStore } from "react";

/** What the direct message panel shows. */
export type ChatDirectView =
  | { kind: "inbox" }
  /** `messageId` opens the conversation at that message (a search result) instead of at its newest. */
  | { kind: "conversation"; id: string; messageId?: string }
  | { kind: "new" }
  | { kind: "info"; id: string }
  | { kind: "add"; id: string };

export interface ChatDirectPanelState {
  open: boolean;
  view: ChatDirectView;
  /**
   * Pinned to the top bar: the messages sit in the toolbar as "Messages" with
   * the unread count, and the panel opens under it; not pinned, they float as
   * the bubble. Kept in this browser.
   */
  pinned: boolean;
}

const INBOX: ChatDirectView = { kind: "inbox" };
/** Where the pinned choice is kept, per browser. */
const PINNED_KEY = "kazan.chat.direct-pinned";

function storedPinned(): boolean {
  try {
    return typeof window !== "undefined" && window.localStorage.getItem(PINNED_KEY) === "true";
  } catch {
    // Storage refused (a private window): the messages float.
    return false;
  }
}

let state: ChatDirectPanelState = { open: false, view: INBOX, pinned: false };
let pinnedRead = false;
const listeners = new Set<() => void>();

function set(next: ChatDirectPanelState): void {
  state = next;
  for (const listener of listeners) listener();
}

function subscribe(listener: () => void): () => void {
  // The choice is read once the page runs in the browser, never on the server.
  if (!pinnedRead) {
    pinnedRead = true;
    const pinned = storedPinned();
    if (pinned !== state.pinned) set({ ...state, pinned });
  }
  listeners.add(listener);
  return () => listeners.delete(listener);
}

const SERVER_STATE: ChatDirectPanelState = { open: false, view: INBOX, pinned: false };

/**
 * The direct message panel's state, one for the page: the floating bubble
 * and the toolbar entry read it, and anything else on the page (a member's
 * "Message" action) can open a conversation through `chatDirectPanel`.
 */
export function useChatDirectPanel(): ChatDirectPanelState {
  return useSyncExternalStore(
    subscribe,
    () => state,
    () => SERVER_STATE,
  );
}

export const chatDirectPanel = {
  /** Opens the panel where it was, or on the inbox the first time. */
  toggle(): void {
    set({ ...state, open: !state.open });
  },
  close(): void {
    set({ ...state, open: false });
  },
  /** Opens the panel on a view. */
  show(view: ChatDirectView): void {
    set({ ...state, open: true, view });
  },
  /** Back to the inbox. */
  inbox(): void {
    set({ ...state, open: true, view: INBOX });
  },
  /** Pins the messages to the top bar or lets them float as the bubble again; the panel stays open. */
  setPinned(pinned: boolean): void {
    try {
      window.localStorage.setItem(PINNED_KEY, String(pinned));
      // eslint-disable-next-line no-empty -- reason: storage refused (a private window): the pin choice holds until the page reloads
    } catch {}
    set({ ...state, pinned });
  },
  /** For tests: the panel closed on its inbox, floating. */
  reset(): void {
    pinnedRead = true;
    set({ open: false, view: INBOX, pinned: false });
  },
};
