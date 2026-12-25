"use client";

import { useEffect, useState, useSyncExternalStore, type ReactNode } from "react";
import { Sheet, SheetContent, SheetDescription, SheetTitle } from "@oba/ui/sky/sheet";

/** Below this width the list needs the whole page, so the details open over it. */
const OVERLAY_QUERY = "(max-width: 1099px)";

/** How long after a click a second one still makes it a double click, as Windows has it by default. */
const DOUBLE_CLICK_MS = 500;

function useIsOverlay(): boolean {
  return useSyncExternalStore(
    (onChange) => {
      const query = window.matchMedia(OVERLAY_QUERY);
      query.addEventListener("change", onChange);
      return () => query.removeEventListener("change", onChange);
    },
    () => window.matchMedia(OVERLAY_QUERY).matches,
    () => false
  );
}

interface DetailsFrameProps {
  /** What the panel holds, for assistive technology. */
  label: string;
  /** What the details are of. */
  subject: string;
  /** Whether a double click on the selected item does something of its own. */
  hasDoubleClick?: boolean;
  onClose: () => void;
  children: ReactNode;
}

/** The panel with the details of the selected item: beside the list, and over the page on a narrow window. */
export function DetailsFrame(props: DetailsFrameProps) {
  const isOverlay = useIsOverlay();

  if (isOverlay) return <DetailsSheet {...props} />;
  return (
    <aside
      aria-label={props.label}
      className="bg-card flex w-80 shrink-0 flex-col overflow-auto border-l px-[22px] py-5"
    >
      {props.children}
    </aside>
  );
}

/**
 * The details over the page. Where a double click opens the item they wait
 * until no second click can follow, as the page behind them would no longer
 * get it.
 */
function DetailsSheet({
  label,
  subject,
  hasDoubleClick = false,
  onClose,
  children,
}: DetailsFrameProps) {
  const [open, setOpen] = useState(!hasDoubleClick);
  useEffect(() => {
    const timer = window.setTimeout(() => setOpen(true), DOUBLE_CLICK_MS);
    return () => window.clearTimeout(timer);
  }, []);

  return (
    <Sheet open={open} onOpenChange={(open) => !open && onClose()}>
      <SheetContent showCloseButton={false} className="w-[min(320px,100vw-2.5rem)] gap-0">
        <SheetTitle className="sr-only">{label}</SheetTitle>
        <SheetDescription className="sr-only">{subject}</SheetDescription>
        <div className="flex min-h-0 flex-1 flex-col overflow-auto px-[22px] py-5">{children}</div>
      </SheetContent>
    </Sheet>
  );
}

/** One name and value of the details; the list is a `dl`. */
export function DetailsRow({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="grid grid-cols-[88px_minmax(0,1fr)] gap-3 py-1.5">
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="wrap-anywhere">{children}</dd>
    </div>
  );
}
