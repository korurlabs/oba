import type { useTranslations } from "next-intl";

/** The translator of the `claudePlan` messages, the words of the Claude plan texts. */
export type ClaudePlanTranslator = ReturnType<typeof useTranslations<"claudePlan">>;

/**
 * The plan fields Claude Code reports for a Claude account. Machines, accounts,
 * sessions and the wall's subscription filter all carry them, so each passes
 * its own object.
 */
export type ClaudePlanFields = {
  accountOrganizationName?: string | null;
  billingType?: string | null;
  seatTier?: string | null;
};

/**
 * The billing types Claude Code reports for an account, each with a readable
 * label in the `claudePlan.billingTypes` messages. The recorder copies the value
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

/** A reported value without its blanks; null when nothing is left. */
function reported(value: string | null | undefined): string | null {
  const trimmed = value?.trim() ?? "";
  return trimmed === "" ? null : trimmed;
}

/** "max_5x" as "Max 5x": separators become spaces and the first letter a capital. */
export function humanize(value: string): string {
  const words = value.replace(/[_-]+/g, " ").replace(/\s+/g, " ").trim();
  return words.charAt(0).toUpperCase() + words.slice(1);
}

/** The billing type's label, else the value humanized; null when none was reported. */
export function billingTypeLabel(
  t: ClaudePlanTranslator,
  billingType: string | null | undefined
): string | null {
  const value = reported(billingType);
  if (value === null) return null;
  return BILLING_TYPES.has(value) ? t(`billingTypes.${value}`) : humanize(value);
}

/** The seat tier humanized, as "Max 5x"; null when none was reported. */
export function seatTierLabel(seatTier: string | null | undefined): string | null {
  const value = reported(seatTier);
  return value === null ? null : humanize(value);
}

/**
 * The plan in one or two words for a narrow cell: the seat tier, else the
 * billing type, as "Max 20x" or "Subscription"; null when neither was reported.
 */
export function planTierText(
  t: ClaudePlanTranslator,
  plan: ClaudePlanFields | null | undefined
): string | null {
  if (plan === null || plan === undefined) return null;
  return seatTierLabel(plan.seatTier) ?? billingTypeLabel(t, plan.billingType);
}

/**
 * The whole plan: the Claude organization, the billing type and the seat tier,
 * readable and joined, as "Acme · Subscription · Max 5x"; null when the account
 * reported none of them.
 */
export function accountPlanText(
  t: ClaudePlanTranslator,
  plan: ClaudePlanFields | null | undefined
): string | null {
  if (plan === null || plan === undefined) return null;
  const parts = [
    reported(plan.accountOrganizationName),
    billingTypeLabel(t, plan.billingType),
    seatTierLabel(plan.seatTier),
  ].filter((part: string | null): part is string => part !== null);
  return parts.length === 0 ? null : parts.join(" · ");
}
