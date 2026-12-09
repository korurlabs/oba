"use client";

import { Children, useId, type ReactNode } from "react";

/**
 * Height and padding for every control in the properties panel. The base
 * controls are `h-11`, which is right for a stacked form but makes a column
 * of label-left rows tall and heavy. Covers all three trigger kinds in use
 * (Input, Radix Select trigger, the shared popover select) -- `min-h-9`
 * overrides the shared select's `min-h-11`, `py-1` keeps text from being
 * squeezed by the base `py-3`.
 */
export const PANEL_CONTROL_CLASS = "h-9 min-h-9 px-3 py-1";

/**
 * One titled section of panel rows. Two columns of rows only when the PANEL
 * itself is at least 36rem wide (`@xl`, a container query against the
 * `@container` on the panel `<aside>`), otherwise one column.
 *
 * Viewport breakpoints cannot decide this. This app's breakpoints are
 * overridden in `@oba/ui` globals.css (`sm` = 320px, `md` = 744px,
 * `lg` = 1440px), so `sm:` already applies on phones, where two 7rem-label
 * rows side by side left ~44px controls. And on the page the panel's width
 * depends on the sidebar, not the viewport. The container query goes two
 * columns in the stacked dialog from 744px and on the stacked page when the
 * sidebar leaves room; the 20rem panel beside the content at `lg` stays one
 * column on its own.
 */
const PANEL_GROUP_CLASS = "grid grid-cols-1 gap-x-6 gap-y-2 @xl:grid-cols-2";

/**
 * Section heading: small, bold (`font-semibold`) foreground text, the weight
 * and colour the app's other bold headings use. Deliberately not CSS
 * `uppercase`: `<html lang>` is not set per locale, and Turkish needs
 * locale-aware casing (i -> İ). `col-span-full` keeps it on its own line in
 * the two-column layout. Its bottom border is the section's divider: the same
 * subtle `border-border` line the form uses elsewhere, 4px under the text,
 * and it spans both columns whenever the panel has two.
 */
const PANEL_HEADING_CLASS =
  "text-foreground border-border col-span-full border-b pb-1 text-xs font-semibold";

/**
 * One titled section of the properties panel: heading, divider, rows. Renders
 * nothing when every row in it is hidden, so a heading or divider never sits
 * over an empty section (and the panel's flex gap skips it too).
 */
export function PanelSection({ title, children }: { title: string; children: ReactNode }) {
  const headingId = useId();
  // `toArray` drops the `false` of a hidden row and keys the rest.
  const rows = Children.toArray(children);
  if (rows.length === 0) return null;
  return (
    <section aria-labelledby={headingId} className={PANEL_GROUP_CLASS}>
      <h3 id={headingId} className={PANEL_HEADING_CLASS}>
        {title}
      </h3>
      {rows}
    </section>
  );
}
