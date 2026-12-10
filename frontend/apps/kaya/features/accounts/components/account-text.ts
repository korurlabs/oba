import type { useTranslations } from "next-intl";

import type { AccountListResponse } from "../schemas";

/** The translator of the `accounts` messages, for the account texts built outside a component. */
export type AccountsTranslator = ReturnType<typeof useTranslations<"accounts">>;

/** The seat tier, else the billing type, else "Not reported". */
export function tierText(
  t: AccountsTranslator,
  account: Pick<AccountListResponse, "seatTier" | "billingType">
): string {
  return account.seatTier || account.billingType || t("notReported");
}

/** The provider organization's name; an account without one is a personal account. */
export function organizationText(
  t: AccountsTranslator,
  account: Pick<AccountListResponse, "accountOrganizationName">
): string {
  return account.accountOrganizationName || t("personal");
}
