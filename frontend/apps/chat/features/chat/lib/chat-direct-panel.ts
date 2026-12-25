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
  /** The control that opened the dialog, which gets the focus back when it closes. */
  opener: HTMLElement | null;
}

const INBOX: ChatDirectView = { kind: "inbox" };
const CLOSED: ChatDirectPanelState = { open: false, view: INBOX, opener: null };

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

/**
 * The control the reader opened the dialog from. A menu closes as its item is
 * chosen, so an item stands for the button that opened its menu.
 */
function focusedOpener(): HTMLElement | null {
  if (typeof document === "undefined") return null;
  const focused = document.activeElement;
  if (!(focused instanceof HTMLElement)) return null;
  const menu = focused.closest('[role="menu"]');
  return menu ? document.getElementById(menu.getAttribute("aria-labelledby") ?? "") : focused;
}

/**
 * Shows a view. The opener is read here, before the dialog is drawn and one
 * of its fields takes the focus, and stays the same from one view to the next.
 */
function open(view: ChatDirectView): void {
  set({ open: true, view, opener: state.open ? state.opener : focusedOpener() });
}

/** Opens the direct messages from anywhere on the page, such as a member's "Message" action. */
export const chatDirectPanel = {
  close(): void {
    set({ ...state, open: false });
  },
  /** Opens a view: a conversation on its page, everything else in the dialog. */
  show(view: ChatDirectView): void {
    open(view);
  },
  /** Opens the search over people, conversations and messages. */
  inbox(): void {
    open(INBOX);
  },
  /** For tests: the dialog closed on its inbox. */
  reset(): void {
    set(CLOSED);
  },
};
