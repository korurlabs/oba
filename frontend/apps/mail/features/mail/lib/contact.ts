import type { MailContact } from "../schemas";

/** Soft tints that dark initials read well on, in light and dark mode. */
const TINTS = ["#7cc3b6", "#b2a6e8", "#e0a08c", "#e2c27a", "#7fb2e0", "#b9d3ea"] as const;

/** The contact as a list names it: a customer's or supplier's people carry their organization. */
export function contactLabel({ name, organization }: MailContact): string {
  return organization ? `${name}, ${organization}` : name;
}

/** Up to two initials, or an @ for a bare address. */
export function initialsOf(name: string): string {
  if (name.includes("@")) return "@";
  const words = name.split(/\s+/).filter(Boolean);
  const [first, last] = [words[0], words.length > 1 ? words[words.length - 1] : undefined];
  return [first, last]
    .map((word) => word?.[0] ?? "")
    .join("")
    .toLocaleUpperCase("tr");
}

/** The same tint for the same name everywhere, so a sender is recognised at a glance. */
export function tintOf(name: string): string {
  const sum = [...name].reduce((total, letter) => total + (letter.codePointAt(0) ?? 0), 0);
  return TINTS[sum % TINTS.length] ?? TINTS[0];
}
