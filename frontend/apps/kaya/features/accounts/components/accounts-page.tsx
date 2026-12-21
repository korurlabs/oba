"use client";

import Link from "next/link";
import { useTranslations } from "next-intl";

import { Badge } from "@oba/ui/sky/badge";
import { FilterPopover, type FilterCategory } from "@oba/ui/sky/filter-popover";
import { InfoTip } from "@oba/ui/sky/info-tip";
import { ListToolbar } from "@oba/ui/sky/list-toolbar";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { ListEmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { SearchInput } from "@oba/ui/sky/search-input";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";
import { accountHref, RelativeTime, UserLink } from "@/components/common";
import { filterLabels, withChosen } from "@/components/common/list-parts";
import { USAGE_TICK_MS } from "@/features/machines/components/usage-data";
import { useMembers } from "@/features/members/hooks/use-members";
import type { MemberResponse } from "@/features/members/schemas";
import { describeError } from "@/lib/api/error-text";
import { planTierText } from "@/lib/claude-plan";
import { useNow } from "@/lib/use-now";

import { useAccounts } from "../hooks/use-accounts";
import { useAccountFilterParams } from "../hooks/use-account-filter-params";
import {
  PROVIDER_LABELS,
  type AccountUser,
  type AccountListResponse,
  type AccountQueryRequest,
} from "../schemas";
import {
  isPersonalAccount,
  organizationText,
  unusedDays,
  type AccountsTranslator,
  type ClaudeOrganizationFields,
} from "./account-text";
import { AccountUsage } from "./account-usage";

/**
 * The users of one account, each linked to their sessions, or an agent to its
 * runs; "No user" without any.
 */
export function AccountUsers({ users }: { users: readonly AccountUser[] }) {
  const t = useTranslations("accounts");
  if (users.length === 0) return <span className="text-muted-foreground">{t("noUser")}</span>;
  return (
    <ul className="flex flex-col gap-0.5">
      {users.map((user: AccountUser) => (
        <li key={user.userId}>
          <UserLink
            userId={user.userId}
            name={user.displayName}
            agent={user.userKind === "AGENT"}
          />
        </li>
      ))}
    </ul>
  );
}

/**
 * "2 active", with "+1 retired" when retired machines also used the account,
 * linked to the machines on the account's page.
 */
export function MachineCount({ account }: { account: AccountListResponse }) {
  const t = useTranslations("accounts");
  const retired = account.machines - account.activeMachines;
  return (
    <Link href={`${accountHref(account.id)}#machines`} className="hover:underline">
      {t("machinesActive", { count: account.activeMachines })}
      {retired > 0 && (
        <span className="text-muted-foreground block text-xs">
          {t("machinesRetired", { count: retired })}
        </span>
      )}
    </Link>
  );
}

/**
 * The Claude organization's name, or an amber "Personal" badge: a personal
 * plan is paid by the person, not by the company, which an admin wants to
 * see at a glance.
 */
export function OrganizationValue({ account }: { account: ClaudeOrganizationFields }) {
  const t = useTranslations("accounts");
  if (isPersonalAccount(account)) {
    return (
      <Badge variant="warning" title={t("personalHelp")}>
        {t("personal")}
      </Badge>
    );
  }
  return <>{organizationText(t, account)}</>;
}

/**
 * The accounts the search finds by account e-mail, Claude organization or
 * user name, ignoring case; an empty search keeps every account. The list holds
 * every account of the organization, so it is searched in the browser.
 */
export function searchAccounts(
  t: AccountsTranslator,
  accounts: readonly AccountListResponse[],
  search: string
): AccountListResponse[] {
  const needle = search.trim().toLowerCase();
  if (needle === "") return [...accounts];
  return accounts.filter((account: AccountListResponse) => {
    const texts = [
      account.accountEmail,
      organizationText(t, account),
      ...account.users.map((user: AccountUser) => user.displayName),
    ];
    return texts.some((text: string) => text.toLowerCase().includes(needle));
  });
}

/**
 * Every Claude account of the organization with its plan, users, machines
 * and current limits, reloaded every minute. `?userId=` keeps one user's
 * accounts, which the User filter shows and clears; the search is kept in
 * the URL too.
 */
export function AccountsPage() {
  const t = useTranslations("accounts");
  const tPlan = useTranslations("claudePlan");
  const tList = useTranslations("listParts");
  const tApi = useTranslations("apiErrors");
  const tTime = useTranslations("time");
  const [{ userId, search }, setFilters] = useAccountFilterParams();
  const params: AccountQueryRequest = userId ? { userId } : {};
  const accounts = useAccounts(params);
  const members = useMembers();
  const now = useNow(USAGE_TICK_MS);
  const all = accounts.data?.data ?? [];
  const rows = searchAccounts(t, all, search);
  // Only Claude accounts are reported today, so a column that never varies is left out.
  const showProvider =
    new Set(all.map((account: AccountListResponse) => account.provider)).size > 1;
  const userCategory: FilterCategory = {
    key: "userId",
    label: t("page.user"),
    mode: "single",
    searchable: true,
    options: withChosen(
      (members.data?.data ?? []).map((member: MemberResponse) => ({
        value: member.userId,
        label: member.displayName,
      })),
      userId
    ),
    value: userId,
    onChange: (value: string | null) => void setFilters({ userId: value }),
  };

  return (
    <div className="flex flex-col gap-6">
      <PageHeading title={t("page.title")} description={t("page.description")} />
      <ListToolbar
        search={
          <SearchInput
            value={search}
            onSearchChange={(next: string | undefined) => void setFilters({ search: next ?? "" })}
            label={t("page.search")}
            placeholder={t("page.searchPlaceholder")}
            clearLabel={tList("clearSearch")}
          />
        }
        filters={
          <FilterPopover
            categories={[userCategory]}
            onClear={() => void setFilters({ userId: null })}
            labels={filterLabels(tList)}
          />
        }
      />
      {members.error !== null && (
        <p className="text-warning-text text-sm" role="status">
          {t("page.membersFailed", { reason: describeError(tApi, members.error) })}
        </p>
      )}
      {accounts.error !== null && accounts.data === undefined ? (
        <LoadError
          title={t("page.loadFailed")}
          message={describeError(tApi, accounts.error)}
          onRetry={() => void accounts.refetch()}
        />
      ) : accounts.data === undefined ? (
        <TableLoading label={t("page.loading")} />
      ) : rows.length === 0 ? (
        <ListEmptyState
          filtered={userId !== null || search !== ""}
          onClearFilters={() => void setFilters({ userId: null, search: "" })}
          labels={{
            emptyTitle: t("page.emptyTitle"),
            emptyDescription: t("page.emptyDescription"),
            filteredTitle: t("page.filteredTitle"),
            filteredDescription: t("page.filteredDescription"),
            clearFilters: tList("clearFilters"),
          }}
        />
      ) : (
        <>
          {accounts.error !== null && (
            <p className="text-warning-text text-sm" role="status">
              {t("page.reloadFailed", { reason: describeError(tApi, accounts.error) })}
            </p>
          )}
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>{t("account")}</TableHead>
                {showProvider && <TableHead>{t("provider")}</TableHead>}
                <TableHead>{t("organization")}</TableHead>
                <TableHead>{t("plan")}</TableHead>
                <TableHead>{t("users")}</TableHead>
                <TableHead>{t("page.machines")}</TableHead>
                <TableHead>
                  <span className="inline-flex items-center gap-1">
                    {t("page.usage")}
                    <InfoTip label={t("page.usageHelp")}>{t("page.usageHelp")}</InfoTip>
                  </span>
                </TableHead>
                <TableHead>{t("lastSeen")}</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {rows.map((account: AccountListResponse) => {
                const plan = planTierText(tPlan, account);
                const unused = unusedDays(account.lastSeenAt, now);
                return (
                  <TableRow key={account.id} className="align-top">
                    <TableCell className="font-medium">
                      <Link href={accountHref(account.id)} className="hover:underline">
                        {account.accountEmail}
                      </Link>
                    </TableCell>
                    {showProvider && (
                      <TableCell>
                        <Badge variant="outline">{PROVIDER_LABELS[account.provider]}</Badge>
                      </TableCell>
                    )}
                    <TableCell>
                      <OrganizationValue account={account} />
                    </TableCell>
                    <TableCell>
                      {plan ?? <span className="text-muted-foreground">{t("notReported")}</span>}
                    </TableCell>
                    <TableCell className="whitespace-normal">
                      <AccountUsers users={account.users} />
                    </TableCell>
                    <TableCell className="whitespace-nowrap tabular-nums">
                      <MachineCount account={account} />
                    </TableCell>
                    <TableCell>
                      <AccountUsage account={account} now={now} compact />
                    </TableCell>
                    <TableCell className="whitespace-nowrap">
                      <RelativeTime
                        value={account.lastSeenAt}
                        now={now}
                        fallback={<span className="text-muted-foreground">{tTime("never")}</span>}
                      />
                      {unused !== null && (
                        <span className="text-warning-text block text-xs">
                          {t("unusedFor", { days: unused })}
                        </span>
                      )}
                    </TableCell>
                  </TableRow>
                );
              })}
            </TableBody>
          </Table>
        </>
      )}
    </div>
  );
}
