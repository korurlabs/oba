import { getInitials } from "@oba/shared/lib/utils";

/** The colours that tell people apart; each person keeps the same one everywhere. */
const COLOURS = ["#7fb2e0", "#e0a08c", "#b2a6e8", "#7cc3b6", "#e2c27a"] as const;

function colourOf(id: string): string {
  let sum = 0;
  for (const char of id) sum = (sum * 31 + char.charCodeAt(0)) % 9973;
  return COLOURS[sum % COLOURS.length] ?? COLOURS[0];
}

/**
 * A person as initials and a first name, with the full name on hover. A user
 * who is gone, or a change nobody is recorded for, shows a dash.
 */
export function PersonName({
  user,
  unknownLabel,
}: {
  user: { id: string; displayName: string | null } | null;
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
      <span
        aria-hidden="true"
        style={{ backgroundColor: colourOf(user.id) }}
        className="grid size-[22px] shrink-0 place-items-center rounded-md text-[9.5px] font-semibold text-[#0d1c2a]"
      >
        {getInitials(name)}
      </span>
      <span className="min-w-0 wrap-anywhere">{name.split(/\s+/)[0]}</span>
    </span>
  );
}
