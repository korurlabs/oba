import type { MachineAccount } from "../schemas";
import type { MachinesTranslator } from "./machine-text";

/**
 * The billing types Claude Code reports for an account, each with a readable
 * label in the `machines.billingTypes` messages. The recorder copies the value
 * verbatim and the server stores any text, so a value missing here is shown
 * through `humanize`, never raw, and never looked up as a message name.
 */
export const BILLING_TYPES: ReadonlySet<string> = new Set([
  "stripe_subscription",
  "stripe_subscription_contracted",
  "stripe_subscription_enterprise_self_serve",
  "apple_subscription",
  "google_play_subscription",
  "aws_marketplace",
  "c4e_consumption_trial",
  "usage_based",
]);

/** "max_5x" as "Max 5x": separators become spaces and the first letter a capital. */
export function humanize(value: string): string {
  const words = value.replace(/[_-]+/g, " ").replace(/\s+/g, " ").trim();
  return words.charAt(0).toUpperCase() + words.slice(1);
}

/** The billing type's label, else the value humanized; null when none was reported. */
export function billingTypeLabel(
  t: MachinesTranslator,
  billingType: string | null | undefined
): string | null {
  if (billingType === null || billingType === undefined || billingType.trim() === "") return null;
  return BILLING_TYPES.has(billingType) ? t(`billingTypes.${billingType}`) : humanize(billingType);
}

/**
 * The second line of the Account cell: the Claude organization, the billing
 * type and the seat tier, readable and joined, as "Acme · Subscription · Max 5x";
 * null when the account reported none of them.
 */
export function accountPlanText(
  t: MachinesTranslator,
  account: MachineAccount | null | undefined
): string | null {
  if (account === null || account === undefined) return null;
  const seatTier = account.seatTier?.trim() ? humanize(account.seatTier) : null;
  const parts = [
    account.accountOrganizationName?.trim() || null,
    billingTypeLabel(t, account.billingType),
    seatTier,
  ].filter((part): part is string => part !== null);
  return parts.length === 0 ? null : parts.join(" · ");
}
