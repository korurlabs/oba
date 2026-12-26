import type { ReactNode } from "react";
import { cn } from "@/lib/utils";

/** The lines of a drawn page: a title, full and shorter lines, and marked words. */
const LINES = {
  text: "Tfmcfsfcfm",
  sheet: "Tfffffffff",
} as const;

const LINE_CLASS: Record<string, string> = {
  T: "h-[5px] w-[55%] bg-line-strong",
  f: "h-[3px] w-full bg-line",
  m: "h-[3px] w-[86%] bg-line",
  s: "h-[3px] w-[68%] bg-line",
  c: "h-[3px] w-[38%] bg-line-mark",
};

/**
 * A drawn page that stands for a document. It is the same for every document
 * of a kind and shows nothing of its content, so it is hidden from
 * assistive technology.
 */
export function PaperSheet({
  kind = "text",
  className,
}: {
  kind?: keyof typeof LINES;
  /** The width, height and padding of the page. */
  className: string;
}) {
  return (
    <span
      aria-hidden="true"
      className={cn(
        "bg-sheet absolute left-1/2 flex -translate-x-1/2 flex-col rounded-sm shadow-(--thumb-shadow)",
        className
      )}
    >
      {[...LINES[kind]].map((line, index) => (
        <span key={index} className={cn("block shrink-0 rounded-[3px]", LINE_CLASS[line])} />
      ))}
    </span>
  );
}

/** The surface a drawn page lies on, which cuts its lower edge off. */
export function PaperSurface({ className, children }: { className?: string; children: ReactNode }) {
  return (
    <span className={cn("bg-thumb relative block shrink-0 overflow-hidden", className)}>
      {children}
    </span>
  );
}
