import type { DeviceOwner } from "../schemas";

/** A person's name, or the email when the profile has no name. */
export function ownerName(owner: DeviceOwner): string | null {
  const name = [owner.firstName, owner.lastName].filter(Boolean).join(" ").trim();
  return name || owner.email;
}
