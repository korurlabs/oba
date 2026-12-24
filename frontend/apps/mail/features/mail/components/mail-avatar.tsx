import { cn } from "@/lib/utils";
import { initialsOf, tintOf } from "../lib/contact";

/** The sender's initials on their tint; decorative, because the name stands beside it. */
export function MailAvatar({ name, className }: { name: string; className?: string }) {
  return (
    <span
      aria-hidden
      className={cn(
        "grid size-[34px] shrink-0 place-items-center rounded-[11px] text-xs font-semibold text-[#0d1c2a]",
        className
      )}
      style={{ backgroundColor: tintOf(name) }}
    >
      {initialsOf(name)}
    </span>
  );
}
