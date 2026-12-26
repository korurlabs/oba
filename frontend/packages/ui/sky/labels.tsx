"use client";

import * as React from "react";

/** Screen-reader texts that sky parts draw themselves, in the user's language. */
export type SkyLabels = {
  /** The name of the icon-only button that closes a dialog or a sheet. */
  close: string;
  /** The name of the button and edge that show or hide the app menu. */
  toggleMenu: string;
  /** The title of the app menu when it opens as a sheet on a small screen. */
  menu: string;
  /** What the app menu holds, read after its title when it opens as a sheet. */
  menuDescription: string;
  /** The name of the edge a viewer drags to make the app menu wider or narrower. */
  resizeMenu: string;
  /** The text of the button at the menu's foot that shrinks it to icons. */
  collapse: string;
  /** What that button does, for screen readers: shrink the menu to icons. */
  collapseMenu: string;
  /** What that button does while the menu shows only icons. */
  expandMenu: string;
};

// English is the fallback for an app that mounts no provider, such as an
// English-only app; every translated app supplies its own texts once.
const SkyLabelsContext = React.createContext<SkyLabels>({
  close: "Close",
  toggleMenu: "Show or hide the menu",
  menu: "Menu",
  menuDescription: "The pages and sections of the app",
  resizeMenu: "Resize the menu",
  collapse: "Collapse",
  collapseMenu: "Collapse menu",
  expandMenu: "Expand menu",
});

/**
 * Supplies the translated texts once for the whole app, so the many dialog and
 * sheet call sites need not pass them one by one.
 */
export function SkyLabelsProvider({
  labels,
  children,
}: {
  labels: SkyLabels;
  children: React.ReactNode;
}) {
  return <SkyLabelsContext.Provider value={labels}>{children}</SkyLabelsContext.Provider>;
}

export function useSkyLabels(): SkyLabels {
  return React.useContext(SkyLabelsContext);
}
