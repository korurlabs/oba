import type { useTranslations } from "next-intl";

import {
  accountPlanText,
  type ClaudePlanFields,
  type ClaudePlanTranslator,
} from "@/lib/claude-plan";

/** The translator of the `accounts` messages, for the account texts built outside a component. */
export type AccountsTranslator = ReturnType<typeof useTranslations<"accounts">>;

/** The Claude organization fields that accounts and machine accounts both carry. */
export type ClaudeOrganizationFields = {
  accountOrganizationUuid?: string | null;
  accountOrganizationName?: string | null;
};

const DAY_MS = 24 * 60 * 60 * 1000;

/**
 * An account unused for this many days may be a seat nobody needs any more,
 * so the list says how long it has been unused.
 */
export const UNUSED_AFTER_DAYS = 30;

function blank(value: string | null | undefined): boolean {
  return (value?.trim() ?? "") === "";
}

/**
 * Whether the account belongs to no Claude organization: a personal plan,
 * paid by the person, which an admin wants to tell from the company's seats.
 * A personal account is one without an organization, so an account whose
 * organization came without a name is not called personal.
 */
export function isPersonalAccount(account: ClaudeOrganizationFields): boolean {
  return blank(account.accountOrganizationUuid) && blank(account.accountOrganizationName);
}

/** The Claude organization's name, "Personal" for an account without one, else "Not reported". */
export function organizationText(t: AccountsTranslator, account: ClaudeOrganizationFields): string {
  const name = account.accountOrganizationName?.trim();
  if (name) return name;
  return isPersonalAccount(account) ? t("personal") : t("notReported");
}

/**
 * The organization, "Personal" when there is none, then the plan, as
 * "Personal · Subscription · Max 5x". A personal plan reads as such at a
 * glance, instead of only lacking the organization part.
 */
export function organizationPlanText(
  t: AccountsTranslator,
  tPlan: ClaudePlanTranslator,
  account: ClaudeOrganizationFields & ClaudePlanFields
): string {
  const plan = accountPlanText(tPlan, {
    billingType: account.billingType,
    seatTier: account.seatTier,
  });
  return [organizationText(t, account), plan]
    .filter((part: string | null): part is string => part !== null)
    .join(" · ");
}

/** Whole days since the account was last used, once that is `UNUSED_AFTER_DAYS` or more; else null. */
export function unusedDays(lastSeenAt: string | null | undefined, now: number): number | null {
  if (lastSeenAt === null || lastSeenAt === undefined) return null;
  const then = Date.parse(lastSeenAt);
  if (Number.isNaN(then)) return null;
  const days = Math.floor((now - then) / DAY_MS);
  return days >= UNUSED_AFTER_DAYS ? days : null;
}

/** The seat tier, else the billing type, else "Not reported". */
export function tierText(
  t: AccountsTranslator,
  account: ClaudePlanFields
): string {
  return account.seatTier || account.billingType || t("notReported");
}
