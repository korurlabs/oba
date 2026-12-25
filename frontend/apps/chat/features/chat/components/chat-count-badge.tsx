import { cn } from "@oba/ui/lib/utils";
import { CHAT_UNREAD_CAP } from "../schemas";

/**
 * The red round count of what asks for the reader: notifications, or unread
 * direct messages. Hidden from screen readers, since the row or button it
 * sits on says the count in words.
 */
export function ChatCountBadge({ count, className }: { count: number; className?: string }) {
  return (
    <span
      aria-hidden
      className={cn(
        "bg-chat-alert grid h-4 min-w-4 shrink-0 place-items-center rounded-full px-1 text-[10px] leading-none font-semibold text-white",
        className,
      )}
    >
      {count >= CHAT_UNREAD_CAP ? `${CHAT_UNREAD_CAP - 1}+` : count}
    </span>
  );
}
