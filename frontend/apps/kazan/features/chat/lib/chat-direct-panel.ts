"use client";

import { useSyncExternalStore } from "react";

/** What the direct message panel shows. */
export type ChatDirectView =
  | { kind: "inbox" }
  | { kind: "conversation"; id: string }
  | { kind: "new" }
  | { kind: "info"; id: string }
  | { kind: "add"; id: string };

export interface ChatDirectPanelState {
  open: boolean;
  view: ChatDirectView;
}

const INBOX: ChatDirectView = { kind: "inbox" };

let state: ChatDirectPanelState = { open: false, view: INBOX };
const listeners = new Set<() => void>();

function set(next: ChatDirectPanelState): void {
  state = next;
  for (const listener of listeners) listener();
}

function subscribe(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

/**
 * The direct message panel's state, one for the page: the floating bubble
 * reads it, and anything else on the page (a member's "Message" action) can
 * open a conversation through `chatDirectPanel`.
 */
export function useChatDirectPanel(): ChatDirectPanelState {
  return useSyncExternalStore(subscribe, () => state, () => state);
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
    set({ open: true, view });
  },
  /** Back to the inbox. */
  inbox(): void {
    set({ open: true, view: INBOX });
  },
  /** For tests: the panel closed on its inbox. */
  reset(): void {
    set({ open: false, view: INBOX });
  },
};
