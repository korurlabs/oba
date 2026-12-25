"use client";

import { useSyncExternalStore } from "react";

/** What the direct message dialog shows; a conversation opens on its own page instead. */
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
}

const INBOX: ChatDirectView = { kind: "inbox" };
const CLOSED: ChatDirectPanelState = { open: false, view: INBOX };

let state = CLOSED;
const listeners = new Set<() => void>();

function set(next: ChatDirectPanelState): void {
  state = next;
  for (const listener of listeners) listener();
}

function subscribe(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

/** What the direct message dialog shows, one for the page. */
export function useChatDirectPanel(): ChatDirectPanelState {
  return useSyncExternalStore(
    subscribe,
    () => state,
    () => CLOSED,
  );
}

/** Opens the direct messages from anywhere on the page, such as a member's "Message" action. */
export const chatDirectPanel = {
  close(): void {
    set({ ...state, open: false });
  },
  /** Opens a view: a conversation on its page, everything else in the dialog. */
  show(view: ChatDirectView): void {
    set({ open: true, view });
  },
  /** Opens the search over people, conversations and messages. */
  inbox(): void {
    set({ open: true, view: INBOX });
  },
  /** For tests: the dialog closed on its inbox. */
  reset(): void {
    set(CLOSED);
  },
};
