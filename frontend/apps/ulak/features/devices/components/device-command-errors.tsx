"use client";

import { useTranslations } from "next-intl";
import { Tooltip, TooltipContent, TooltipProvider, TooltipTrigger } from "@oba/ui/sky/tooltip";
import type { DeviceCommandError } from "../schemas";

const errorLabel = (error: DeviceCommandError) => `${error.errorDomain} ${error.errorCode}`;

/**
 * The errors a Mac reported for one command, by Apple's domain and code. The
 * table row stays one line: it shows the first error and how many follow, and
 * the full list opens on hover or keyboard focus and is the trigger's
 * accessible name. A command without reported errors reads as a dash.
 */
export function DeviceCommandErrors({ errors }: { errors: DeviceCommandError[] }) {
  const t = useTranslations("devices.commands");
  const first = errors[0];
  if (!first) return <span className="text-muted-foreground text-sm">-</span>;

  const labels = errors.map(errorLabel);

  return (
    <TooltipProvider delayDuration={0}>
      <Tooltip>
        <TooltipTrigger asChild>
          <button
            type="button"
            aria-label={t("errorList", { errors: labels.join(", ") })}
            className="focus-visible:ring-ring flex max-w-[260px] items-center gap-1.5 rounded-sm text-sm outline-none focus-visible:ring-2"
          >
            <span className="truncate font-mono text-xs">{labels[0]}</span>
            {errors.length > 1 && (
              <span className="text-muted-foreground shrink-0 text-xs">
                {t("moreErrors", { count: errors.length - 1 })}
              </span>
            )}
          </button>
        </TooltipTrigger>
        <TooltipContent className="max-w-sm">
          <ul className="flex flex-col gap-1 font-mono">
            {labels.map((label, index) => (
              <li key={`${index}-${label}`}>{label}</li>
            ))}
          </ul>
        </TooltipContent>
      </Tooltip>
    </TooltipProvider>
  );
}
