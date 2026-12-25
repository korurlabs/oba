"use client";

import { useId } from "react";
import { cn } from "@/lib/utils";

/**
 * The page title as a field that looks like the title itself. A hidden copy of
 * the text gives the field its height, so a long title wraps in full.
 */
export function PageTitleField({
  value,
  label,
  error,
  disabled,
  onChange,
}: {
  value: string;
  label: string;
  error: string | null;
  disabled: boolean;
  onChange: (title: string) => void;
}) {
  const errorId = useId();

  return (
    <div className="flex flex-col gap-1">
      <h1 className="grid break-words">
        <span aria-hidden="true" className="invisible col-start-1 row-start-1 whitespace-pre-wrap">
          {value || label}{" "}
        </span>
        <textarea
          rows={1}
          value={value}
          placeholder={label}
          aria-label={label}
          aria-invalid={error !== null}
          aria-describedby={error === null ? undefined : errorId}
          disabled={disabled}
          // A title is one line of text, however it is typed or pasted.
          onChange={(event) => onChange(event.target.value.replace(/\s*\n\s*/g, " "))}
          onKeyDown={(event) => {
            if (event.key === "Enter") event.preventDefault();
          }}
          className={cn(
            "col-start-1 row-start-1 w-full resize-none overflow-hidden bg-transparent p-0 outline-none",
            "placeholder:text-muted-foreground/60 [letter-spacing:inherit] [font:inherit]"
          )}
        />
      </h1>
      {error !== null && (
        <p id={errorId} role="alert" className="text-destructive text-sm">
          {error}
        </p>
      )}
    </div>
  );
}
