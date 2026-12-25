"use client";

import { useCallback, useSyncExternalStore } from "react";

export type LibraryLayout = "list" | "grid";

const STORAGE_KEY = "drive.library-layout";
const listeners = new Set<() => void>();
/** The choice of this visit, for a browser that refuses to store it. */
let chosen: LibraryLayout | null = null;

function read(): LibraryLayout {
  if (chosen !== null) return chosen;
  try {
    return window.localStorage.getItem(STORAGE_KEY) === "grid" ? "grid" : "list";
  } catch (error) {
    console.warn("[library-layout] the stored layout could not be read:", error);
    chosen = "list";
    return chosen;
  }
}

function subscribe(onChange: () => void): () => void {
  listeners.add(onChange);
  return () => listeners.delete(onChange);
}

/**
 * Whether the files show as a list or as a grid. The browser remembers it, so
 * it holds in every folder and on the next visit; the server renders a list.
 */
export function useLibraryLayout(): [LibraryLayout, (layout: LibraryLayout) => void] {
  const layout = useSyncExternalStore<LibraryLayout>(subscribe, read, () => "list");
  const setLayout = useCallback((next: LibraryLayout) => {
    chosen = next;
    try {
      window.localStorage.setItem(STORAGE_KEY, next);
    } catch (error) {
      // The choice still holds for this visit; only the next one starts as a list.
      console.warn("[library-layout] the layout could not be stored:", error);
    }
    listeners.forEach((listener) => listener());
  }, []);
  return [layout, setLayout];
}
