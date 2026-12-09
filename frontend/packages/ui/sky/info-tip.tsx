"use client";

import * as React from "react";
import { Info } from "lucide-react";

import { Tooltip, TooltipContent, TooltipProvider, TooltipTrigger } from "./tooltip";

/**
 * An info icon that explains a control in a tooltip, so the explanation is at
 * hand without taking a line of the page. It is its own button, never inside
 * a label, so a click on the label does not toggle the control it explains.
 */
export function InfoTip({
  label,
  children,
  contentClassName = "max-w-xs",
}: {
  label: string;
  children: React.ReactNode;
  /** The tooltip's width; a longer explanation passes a wider one. */
  contentClassName?: string;
}) {
  return (
    <TooltipProvider delayDuration={0}>
      <Tooltip>
        <TooltipTrigger asChild>
          <button
            type="button"
            aria-label={label}
            className="text-muted-foreground hover:text-foreground focus-visible:ring-ring rounded-full outline-none focus-visible:ring-2"
          >
            <Info className="size-4" />
          </button>
        </TooltipTrigger>
        <TooltipContent className={contentClassName}>{children}</TooltipContent>
      </Tooltip>
    </TooltipProvider>
  );
}
