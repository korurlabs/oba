"use client";

import { useCallback, useState, useSyncExternalStore } from "react";

export type ChatSidePanelKind = "threads" | "pins" | "members" | "search";

const MEMBERS_HIDDEN_KEY = "chat.members-hidden";
/** From this width the members fit beside the messages without squeezing them. */
const WIDE_QUERY = "(min-width: 1100px)";

const listeners = new Set<() => void>();
/** What this page set last; it also holds when the browser refuses storage. */
let membersHidden: boolean | null = null;

function readMembersHidden(): boolean {
  if (membersHidden !== null) return membersHidden;
  try {
    return window.localStorage.getItem(MEMBERS_HIDDEN_KEY) === "true";
    // eslint-disable-next-line no-empty -- reason: a per-browser preference; unreadable storage only means the members show as by default
  } catch {}
  return false;
}

function writeMembersHidden(hidden: boolean): void {
  membersHidden = hidden;
  try {
    window.localStorage.setItem(MEMBERS_HIDDEN_KEY, String(hidden));
    // eslint-disable-next-line no-empty -- reason: a per-browser preference; when storage refuses the write, the choice still holds until the page is left
  } catch {}
  for (const listener of listeners) listener();
}

function subscribeMembers(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

function subscribeWide(listener: () => void): () => void {
  const query = window.matchMedia(WIDE_QUERY);
  query.addEventListener("change", listener);
  return () => query.removeEventListener("change", listener);
}

const readWide = () => window.matchMedia(WIDE_QUERY).matches;
const serverFalse = () => false;

/**
 * Which panel stands at the right of the messages; there is one at a time.
 * On a wide window the members stand there until the reader closes them,
 * in every channel and on the next visit; another panel, or the open thread,
 * takes their place and gives it back when it closes. On a narrower window
 * nothing opens by itself, but a search in the URL (a reload, a shared link)
 * opens with its results.
 */
export function useChatSidePanel({ threadOpen, onCloseThread, searchText = null, searchFieldInPanel = false }: {
  threadOpen: boolean;
  onCloseThread: () => void;
  /** The searched text of the URL. */
  searchText?: string | null;
  /** The panel holds the search field, so it also stands without a text. */
  searchFieldInPanel?: boolean;
}) {
  const [chosen, setChosen] = useState<ChatSidePanelKind | null>(searchText ? "search" : null);
  // Also behind an open thread: results without a text would come back as an empty panel.
  const closeSearch = useCallback(() => setChosen((kind) => (kind === "search" ? null : kind)), []);
  const [followedText, setFollowedText] = useState(searchText);
  if (followedText !== searchText) {
    setFollowedText(searchText);
    // The text goes with its channel: another channel's link has none.
    if (!searchText && !searchFieldInPanel) closeSearch();
  }
  const wide = useSyncExternalStore(subscribeWide, readWide, serverFalse);
  const hidden = useSyncExternalStore(subscribeMembers, readMembersHidden, serverFalse);
  const panel: ChatSidePanelKind | null = threadOpen ? null : (chosen ?? (wide && !hidden ? "members" : null));

  const open = useCallback(
    (kind: ChatSidePanelKind) => {
      if (threadOpen) onCloseThread();
      const standsByItself = kind === "members" && wide;
      if (standsByItself) writeMembersHidden(false);
      setChosen(standsByItself ? null : kind);
    },
    [onCloseThread, threadOpen, wide],
  );

  const close = useCallback(() => {
    if (panel === "members" && wide) writeMembersHidden(true);
    setChosen(null);
  }, [panel, wide]);

  const toggle = useCallback(
    (kind: ChatSidePanelKind) => (kind === panel ? close() : open(kind)),
    [close, open, panel],
  );

  return { panel, open, close, closeSearch, toggle };
}
