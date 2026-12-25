"use client";

import type { ReactNode } from "react";
import { Loader2 } from "lucide-react";

/**
 * What the list of a panel is doing: it loads, it has nothing to show
 * (`children`), or it shows its entries, which only a screen reader needs to
 * be told. It stays in the page while its text changes, so each change is
 * heard; a failure is an alert of its own.
 */
export function ChatPanelStatus({
  loading,
  shown,
  children,
}: {
  /** The text while the list loads. */
  loading: string | null;
  /** Says how many entries are shown. */
  shown: string | null;
  children: ReactNode;
}) {
  return (
    <div role="status" className="text-chat-muted text-center text-xs">
      {loading ? (
        <p className="flex items-center justify-center gap-2 py-8">
          <Loader2 className="h-4 w-4 animate-spin" aria-hidden />
          {loading}
        </p>
      ) : shown ? (
        <span className="sr-only">{shown}</span>
      ) : (
        children
      )}
    </div>
  );
}
