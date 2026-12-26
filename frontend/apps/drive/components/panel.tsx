import { useId, type ReactNode } from "react";
import { cn } from "@/lib/utils";

/** A white bordered panel on the tinted page, under its own heading. */
export function Panel({
  title,
  className,
  bodyClassName,
  children,
}: {
  title: string;
  className?: string;
  bodyClassName?: string;
  children: ReactNode;
}) {
  const headingId = useId();
  return (
    <section
      aria-labelledby={headingId}
      className={cn("bg-card shrink-0 overflow-hidden rounded-lg border", className)}
    >
      <h2
        id={headingId}
        className="bg-band flex min-h-[38px] items-center border-b px-4 py-2 text-sm leading-snug"
      >
        {title}
      </h2>
      <div className={cn("px-4 pt-3 pb-4 text-[13px]", bodyClassName)}>{children}</div>
    </section>
  );
}

/**
 * One name and value of a panel's list; the list is a `dl`. A value that is
 * not there leaves its name out too.
 */
export function PanelRow({ label, children }: { label: string; children: ReactNode }) {
  if (children === null || children === undefined || children === false || children === "")
    return null;
  return (
    <div className="grid grid-cols-[110px_minmax(0,1fr)] gap-3 py-1 leading-[1.45]">
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="wrap-anywhere">{children}</dd>
    </div>
  );
}
