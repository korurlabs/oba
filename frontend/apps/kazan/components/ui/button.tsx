import * as React from "react";
import { Slot } from "@radix-ui/react-slot";
import { cva, type VariantProps } from "class-variance-authority";

import { cn } from "@/lib/utils";

const buttonVariants = cva(
  "inline-flex items-center justify-center gap-2 whitespace-nowrap rounded-none text-sm cursor-pointer font-medium transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-2 disabled:pointer-events-none disabled:opacity-50 [&_svg]:pointer-events-none [&_svg]:size-4 [&_svg]:shrink-0",
  {
    variants: {
      variant: {
        // Primary (CTA): flat Korur blue in the strong shade, which keeps white
        // text readable, and a deeper shade on hover instead of a lift and glow.
        // The dark theme lightens both shades, so its text turns dark.
        default:
          "bg-korur-blue-strong text-white dark:text-primary-foreground border border-korur-blue-strong hover:bg-korur-blue-deep hover:border-korur-blue-deep",
        // Secondary: a card-coloured plate with a hairline rim.
        secondary:
          "bg-card border border-border text-foreground hover:bg-primary/5 hover:border-primary/40",
        // Ghost: no rim until hovered.
        ghost: "text-foreground hover:bg-accent hover:[&_svg]:text-foreground",
        // Destructive/Danger
        destructive: "bg-error text-white border border-error hover:bg-error/90",
        // Outline: a hairline rim that turns primary on hover.
        outline:
          "border border-border bg-transparent text-foreground hover:bg-primary/5 hover:border-primary/40 hover:[&_svg]:text-current",
        // Link
        link: "text-primary underline-offset-4 hover:underline",
      },
      size: {
        default: "h-10 px-5 py-2",
        sm: "h-8 px-3 text-xs",
        lg: "h-11 px-8 text-base",
        icon: "h-10 w-10",
        "icon-sm": "h-8 w-8",
        "icon-lg": "h-12 w-12",
      },
    },
    defaultVariants: {
      variant: "default",
      size: "default",
    },
  }
);

export interface ButtonProps
  extends React.ButtonHTMLAttributes<HTMLButtonElement>, VariantProps<typeof buttonVariants> {
  asChild?: boolean;
}

const Button = React.forwardRef<HTMLButtonElement, ButtonProps>(
  ({ className, variant, size, asChild = false, ...props }, ref) => {
    const Comp = asChild ? Slot : "button";
    return (
      <Comp
        data-slot="button"
        className={cn(buttonVariants({ variant, size, className }))}
        ref={ref}
        {...props}
      />
    );
  }
);
Button.displayName = "Button";

export { Button, buttonVariants };
