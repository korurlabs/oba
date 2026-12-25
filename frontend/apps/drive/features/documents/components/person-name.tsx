import { getInitials } from "@oba/shared/lib/utils";
import type { DocumentUser } from "@oba/shared/features/documents/schemas";
import { Avatar, AvatarFallback } from "@oba/ui/components/avatar";
import { cn } from "@/lib/utils";

const COLOUR_CLASSES = [
  "bg-person-1",
  "bg-person-2",
  "bg-person-3",
  "bg-person-4",
  "bg-person-5",
] as const;

/** The colour of a person by their id, so each keeps the same one everywhere. */
function colourOf(id: string): string | undefined {
  let sum = 0;
  for (const char of id) sum = (sum * 31 + char.charCodeAt(0)) % 9973;
  return COLOUR_CLASSES[sum % COLOUR_CLASSES.length];
}

/**
 * A person as initials and a first name, with the full name on hover. A user
 * who is gone, or a change nobody is recorded for, shows a dash.
 */
export function PersonName({
  user,
  unknownLabel,
}: {
  user: DocumentUser | null;
  unknownLabel: string;
}) {
  const name = user?.displayName?.trim();
  if (!user || !name) {
    return (
      <span className="text-muted-foreground" title={unknownLabel}>
        -
      </span>
    );
  }
  return (
    <span className="text-body flex min-w-0 items-center gap-[7px]" title={name}>
      <Avatar aria-hidden="true" className="size-[22px] rounded-md">
        <AvatarFallback
          className={cn("text-person rounded-md text-[9.5px] font-semibold", colourOf(user.id))}
        >
          {getInitials(name)}
        </AvatarFallback>
      </Avatar>
      <span className="min-w-0 wrap-anywhere">{name.split(/\s+/)[0]}</span>
    </span>
  );
}
