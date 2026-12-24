import * as React from "react";

import { cn } from "@/lib/utils";

const Textarea = React.forwardRef<HTMLTextAreaElement, React.ComponentProps<"textarea">>(
  ({ className, ...props }, ref) => {
    return (
      <textarea
        data-slot="textarea"
        className={cn(
          "border-input bg-background dark:bg-input/30 text-foreground flex min-h-[60px] w-full rounded-md border px-4 py-3 text-sm shadow-xs transition-colors duration-150",
          "placeholder:text-muted-foreground",
          "hover:border-primary/75 dark:hover:bg-input/50",
          "focus:border-primary focus:outline-none",
          "disabled:bg-muted disabled:cursor-not-allowed disabled:opacity-50",
          className
        )}
        ref={ref}
        {...props}
      />
    );
  }
);
Textarea.displayName = "Textarea";

export { Textarea };
