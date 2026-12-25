import { cn } from "@/lib/utils";
import { initialsOf, tintOf } from "../lib/contact";

/**
 * The sender's initials on their tint; decorative, because the name stands
 * beside it. A sender found dangerous gets the red one, and not the tint of
 * whom they pretend to be.
 */
export function MailAvatar({
  name,
  isDangerous = false,
  className,
}: {
  name: string;
  isDangerous?: boolean;
  className?: string;
}) {
  return (
    <span
      aria-hidden
      className={cn(
        "grid size-[34px] shrink-0 place-items-center rounded-[11px] text-xs font-semibold text-[#0d1c2a]",
        isDangerous && "bg-danger-tint",
        className
      )}
      style={isDangerous ? undefined : { backgroundColor: tintOf(name) }}
    >
      {initialsOf(name)}
    </span>
  );
}
