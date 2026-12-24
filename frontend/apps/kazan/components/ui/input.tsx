import * as React from "react";

import { cn } from "@/lib/utils";

export interface InputProps extends React.ComponentProps<"input"> {
  error?: boolean;
}

const Input = React.forwardRef<HTMLInputElement, InputProps>(
  ({ className, type, error, ...props }, ref) => {
    return (
      <input
        data-slot="input"
        type={type}
        className={cn(
          "border-input bg-background dark:bg-input/30 text-foreground flex h-11 w-full rounded-md border px-4 py-3 text-sm shadow-xs transition-colors duration-150",
          "placeholder:text-muted-foreground",
          "hover:border-primary/75 dark:hover:bg-input/50",
          "focus:border-primary focus:outline-none",
          "disabled:bg-muted disabled:cursor-not-allowed disabled:opacity-50",
          "file:text-foreground file:border-0 file:bg-transparent file:text-sm file:font-medium",
          error && "border-error focus:border-error",
          className
        )}
        aria-invalid={error || undefined}
        ref={ref}
        {...props}
      />
    );
  }
);
Input.displayName = "Input";

export { Input };
