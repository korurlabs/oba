"use client";

import Link from "next/link";
import { useTranslations } from "next-intl";
import type { ReactNode } from "react";
import { MessagesSquare } from "lucide-react";

import { Button } from "@oba/ui/sky/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@oba/ui/sky/card";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { EmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { accountSessionsHref, machineHref, RelativeTime, UserLink } from "@/components/common";
import { MachinesTable } from "@/features/machines/components";
import { USAGE_TICK_MS } from "@/features/machines/components/usage-data";
import { useMachines } from "@/features/machines/hooks/use-machines";
import { ERROR_CODES, SkillsApiError } from "@/lib/api/errors";
import { describeError } from "@/lib/api/error-text";
import { accountPlanText, humanize } from "@/lib/claude-plan";
import { ageText, dateTimeText } from "@/lib/format-time";
import { useNow } from "@/lib/use-now";

import { useAccount } from "../hooks/use-accounts";
import {
  AccountProvider,
  PROVIDER_LABELS,
  providerReportsUsage,
  type AccountUser,
  type AccountDetailResponse,
} from "../schemas";
import { AccountUsage } from "./account-usage";
import { OrganizationValue } from "./accounts-page";

function Row({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="grid grid-cols-1 gap-1 py-2 sm:grid-cols-[12rem_1fr] sm:gap-4">
      <dt className="text-muted-foreground text-sm">{label}</dt>
      <dd className="min-w-0 text-sm break-words">{children}</dd>
    </div>
  );
}

function Missing() {
  const t = useTranslations("accounts");
  return <span className="text-muted-foreground">{t("notReported")}</span>;
}

/** The sessions wall filtered on one Claude organization, which its filter takes by id. */
function organizationSessionsHref(organizationUuid: string): string {
  return `/?accountOrganizationUuid=${encodeURIComponent(organizationUuid)}`;
}

function UsersCard({ users, now }: { users: readonly AccountUser[]; now: number }) {
  const t = useTranslations("accounts");
  const tTime = useTranslations("time");
  return (
    <Card>
      <CardHeader>
        <CardTitle>{t("users")}</CardTitle>
      </CardHeader>
      <CardContent>
        {users.length === 0 ? (
          <p className="text-muted-foreground text-sm">{t("noUser")}</p>
        ) : (
          <ul className="divide-y">
            {users.map((user: AccountUser) => (
              <li key={user.userId} className="flex min-w-0 flex-col py-2 text-sm">
                <UserLink
                  userId={user.userId}
                  name={user.displayName}
                  agent={user.userKind === "AGENT"}
                  className="break-all"
                />
                <span className="text-muted-foreground text-xs">
                  {t("detail.lastUsed", {
                    age: ageText(tTime, user.lastSeenAt, now).toLowerCase(),
                  })}
                </span>
              </li>
            ))}
          </ul>
        )}
      </CardContent>
    </Card>
  );
}

/**
 * The limits the account's newest snapshot shows, with the machine that
 * reported it linked, so a high usage can be followed to where it comes from.
 */
function CurrentUsageCard({ account, now }: { account: AccountDetailResponse; now: number }) {
  const t = useTranslations("accounts.detail");
  const reporter = account.usage.reportedByMachineName;
  const reporterId = account.usage.reportedByMachineId;
  return (
    <Card>
      <CardHeader>
        <CardTitle>{t("currentUsage")}</CardTitle>
        {providerReportsUsage(account.provider) && reporter && (
          <CardDescription>
            {t.rich("reportedBy", {
              name: reporter,
              machine: (chunks) =>
                reporterId ? (
                  <Link href={machineHref(reporterId)} className="text-foreground hover:underline">
                    {chunks}
                  </Link>
                ) : (
                  <span className="text-foreground">{chunks}</span>
                ),
            })}
          </CardDescription>
        )}
      </CardHeader>
      <CardContent>
        <AccountUsage account={account} now={now} />
      </CardContent>
    </Card>
  );
}

/**
 * The machines whose latest account is this one, retired ones included. The
 * account and its limits are on this page already, so those columns are left out.
 */
function AccountMachines({ accountId, now }: { accountId: string; now: number }) {
  const t = useTranslations("accounts.detail");
  const tApi = useTranslations("apiErrors");
  const machines = useMachines({ accountId });
  const rows = machines.data?.data ?? [];
  if (machines.error !== null && machines.data === undefined) {
    return (
      <LoadError
        title={t("machinesLoadFailed")}
        message={describeError(tApi, machines.error)}
        onRetry={() => void machines.refetch()}
      />
    );
  }
  if (machines.data === undefined) return <TableLoading label={t("machinesLoading")} />;
  if (rows.length === 0) {
    return <EmptyState title={t("noMachines")} description={t("noMachinesDescription")} />;
  }
  return <MachinesTable machines={rows} now={now} hide={["account", "usage"]} />;
}

/**
 * One Claude account: its organization and plan, the users who use it, the
 * limits the recorder last reported, and the machines on it.
 */
export function AccountDetail({ accountId }: { accountId: string }) {
  const t = useTranslations("accounts");
  const tPlan = useTranslations("claudePlan");
  const tApi = useTranslations("apiErrors");
  const tTime = useTranslations("time");
  const account = useAccount(accountId);
  const now = useNow(USAGE_TICK_MS);
  const data = account.data?.data ?? null;

  if (account.error !== null && data === null) {
    if (
      account.error instanceof SkillsApiError &&
      account.error.status === 404 &&
      account.error.code === ERROR_CODES.NOT_FOUND
    ) {
      return (
        <EmptyState
          title={t("detail.notFoundTitle")}
          description={t("detail.notFoundDescription")}
        />
      );
    }
    return (
      <LoadError
        title={t("detail.loadFailed")}
        message={describeError(tApi, account.error)}
        onRetry={() => void account.refetch()}
      />
    );
  }
  if (data === null) return <TableLoading label={t("detail.loading")} />;

  const plan = accountPlanText(tPlan, { billingType: data.billingType, seatTier: data.seatTier });
  const organizationType = data.organizationType?.trim();
  const organizationUuid = data.accountOrganizationUuid?.trim();
  return (
    <div className="flex flex-col gap-6">
      <PageHeading
        title={data.accountEmail}
        back={{ href: "/accounts", label: t("page.title") }}
        actions={
          <Button asChild variant="outline" size="sm">
            <Link href={accountSessionsHref(data.id)}>
              <MessagesSquare aria-hidden />
              {t("detail.sessions")}
            </Link>
          </Button>
        }
        description={
          <div className="text-muted-foreground flex flex-wrap items-center gap-2">
            <span className="text-foreground">
              <OrganizationValue account={data} />
            </span>
            {plan !== null && <span>{plan}</span>}
            {data.lastSeenAt && (
              <span>
                {t("detail.lastUsedAge", {
                  age: ageText(tTime, data.lastSeenAt, now).toLowerCase(),
                })}
              </span>
            )}
          </div>
        }
      />
      <div className="grid gap-6 lg:grid-cols-[1fr_20rem]">
        <Card className="self-start">
          <CardHeader>
            <CardTitle>{t("account")}</CardTitle>
          </CardHeader>
          <CardContent>
            <dl className="divide-y">
              {data.provider !== AccountProvider.CLAUDE && (
                <Row label={t("provider")}>{PROVIDER_LABELS[data.provider]}</Row>
              )}
              <Row label={t("organization")}>
                <div className="flex flex-col items-start gap-1">
                  <OrganizationValue account={data} />
                  {organizationUuid && (
                    <Link
                      href={organizationSessionsHref(organizationUuid)}
                      className="text-muted-foreground text-xs hover:underline"
                    >
                      {t("detail.organizationSessions")}
                    </Link>
                  )}
                </div>
              </Row>
              <Row label={t("plan")}>{plan ?? <Missing />}</Row>
              {organizationType && (
                <Row label={t("detail.organizationType")}>{humanize(organizationType)}</Row>
              )}
              <Row label={t("detail.machines")}>
                <Link href="#machines" className="hover:underline">
                  {t("detail.machinesSummary", {
                    active: data.activeMachines,
                    retired: data.machines - data.activeMachines,
                  })}
                </Link>
              </Row>
              <Row label={t("lastSeen")}>
                {data.lastSeenAt
                  ? `${ageText(tTime, data.lastSeenAt, now)} (${dateTimeText(tTime, data.lastSeenAt)})`
                  : t("detail.never")}
              </Row>
              <Row label={t("detail.firstSeen")}>
                <RelativeTime value={data.createdAt} now={now} />
              </Row>
            </dl>
          </CardContent>
        </Card>
        <div className="flex flex-col gap-6">
          <UsersCard users={data.users} now={now} />
          <CurrentUsageCard account={data} now={now} />
        </div>
      </div>
      <Card id="machines" className="scroll-mt-6">
        <CardHeader>
          <CardTitle>{t("detail.machinesTitle")}</CardTitle>
        </CardHeader>
        <CardContent>
          <AccountMachines accountId={data.id} now={now} />
        </CardContent>
      </Card>
    </div>
  );
}
