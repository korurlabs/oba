"use client";

import Link from "next/link";
import { useTranslations } from "next-intl";

import { Badge } from "@oba/ui/sky/badge";
import { InfoTip } from "@oba/ui/sky/info-tip";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";
import { AccountLink, machineHref, RelativeTime, UserLink } from "@/components/common";
import { organizationPlanText } from "@/features/accounts/components/account-text";

import type { MachineAgent, MachineResponse } from "../schemas";
import { MachineActions } from "./machine-actions";
import { isStale, machineHealth } from "./machine-health";
import { MachineHealthBadge } from "./machine-health-badge";
import { cloudKeyAgent, ownerMembership } from "./machine-text";
import { MachineUsageCompact } from "./machine-usage";

/**
 * Why a machine names no Claude account. Before any data arrived nothing is
 * known yet; after it, Claude Code runs on an API key or sent no login, and
 * a known account is never cleared by a later empty report.
 */
export function NoAccount({ lastSeenAt }: { lastSeenAt: string | null | undefined }) {
  const t = useTranslations("machines");
  if (lastSeenAt === null || lastSeenAt === undefined) {
    return <span className="text-muted-foreground">{t("noData")}</span>;
  }
  return (
    <span className="text-muted-foreground" title={t("noLoginHelp")}>
      {t("noLogin")}
    </span>
  );
}

/**
 * A marker beside the owner's name when their membership is not an active
 * one: disabled, or no longer a member, with what that means on hover.
 */
export function OwnerMembershipBadge({
  machine,
}: {
  machine: Pick<MachineResponse, "memberStatus">;
}) {
  const t = useTranslations("machines.owner");
  const membership = ownerMembership(machine);
  if (membership === null) return null;
  return (
    <Badge variant={membership === "disabled" ? "warning" : "muted"} title={t(`${membership}Hint`)}>
      {t(membership)}
    </Badge>
  );
}

/** No agents: the list is not needed, may not be read by the viewer, or is still loading. */
const NO_AGENTS: ReadonlyMap<string, MachineAgent> = new Map();

/** Columns a page may leave out because it already shows their value, such as an account's page. */
export type MachinesTableColumn = "account" | "usage";

export type MachinesTableProps = {
  machines: readonly MachineResponse[];
  now: number;
  /**
   * The organization's agents by user id, which mark the cloud keys among the
   * machines that leave out their user's kind.
   */
  agents?: ReadonlyMap<string, MachineAgent>;
  hide?: readonly MachinesTableColumn[];
};

/**
 * One row per machine: name with its Claude Code version, owner, Claude
 * account with its plan, limits used, last data received, sessions and
 * health, with the actions the viewer may take in a row menu. An agent's
 * machine is shown as the agent's cloud key, with the agent as its owner.
 * Every cell holds at most two short lines, so rows keep one height; a long
 * name, email or plan is cut and shown whole on hover.
 */
export function MachinesTable({
  machines,
  now,
  agents = NO_AGENTS,
  hide = [],
}: MachinesTableProps) {
  const t = useTranslations("machines");
  const tAccounts = useTranslations("accounts");
  const tPlan = useTranslations("claudePlan");
  const tTime = useTranslations("time");
  const showAccount = !hide.includes("account");
  const showUsage = !hide.includes("usage");
  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>{t("table.name")}</TableHead>
          <TableHead>{t("table.user")}</TableHead>
          {showAccount && <TableHead>{t("table.account")}</TableHead>}
          {showUsage && (
            <TableHead>
              <span className="inline-flex items-center gap-1">
                {t("table.usage")}
                <InfoTip label={t("table.usageHelp")}>{t("table.usageHelp")}</InfoTip>
              </span>
            </TableHead>
          )}
          <TableHead>{t("table.lastSeen")}</TableHead>
          <TableHead className="text-right">{t("table.sessions")}</TableHead>
          <TableHead>{t("table.health")}</TableHead>
          <TableHead className="w-10">
            <span className="sr-only">{t("table.actions")}</span>
          </TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {machines.map((machine: MachineResponse) => {
          const email = machine.account?.accountEmail;
          const plan = machine.account
            ? organizationPlanText(tAccounts, tPlan, machine.account)
            : null;
          const agent = cloudKeyAgent(machine, agents);
          const version = machine.claudeCodeVersion
            ? t("table.version", { version: machine.claudeCodeVersion })
            : null;
          const subtitle =
            agent === null
              ? version
              : [t("cloudKey"), version]
                  .filter((part: string | null): part is string => part !== null)
                  .join(" · ");
          return (
            <TableRow key={machine.id} className="h-13">
              <TableCell>
                <div className="flex max-w-56 flex-col">
                  <Link
                    href={machineHref(machine.id)}
                    className="truncate font-medium hover:underline"
                    title={machine.machineName}
                  >
                    {machine.machineName}
                  </Link>
                  {subtitle !== null && (
                    <span className="text-muted-foreground truncate text-xs">{subtitle}</span>
                  )}
                </div>
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <div className="flex flex-col">
                  <div className="flex items-center gap-1.5">
                    <UserLink
                      userId={machine.userId}
                      name={agent?.name ?? machine.userDisplayName}
                      agent={agent !== null}
                    />
                    <OwnerMembershipBadge machine={machine} />
                  </div>
                  {agent !== null && (
                    <span className="text-muted-foreground text-xs">{t("table.agent")}</span>
                  )}
                </div>
              </TableCell>
              {showAccount && (
                <TableCell>
                  {machine.account ? (
                    <div className="flex max-w-64 flex-col">
                      <span className="truncate" title={email ?? undefined}>
                        <AccountLink accountId={machine.account.id} label={email} />
                      </span>
                      <span
                        className="text-muted-foreground truncate text-xs"
                        title={plan ?? undefined}
                      >
                        {plan}
                      </span>
                    </div>
                  ) : (
                    <NoAccount lastSeenAt={machine.lastSeenAt} />
                  )}
                </TableCell>
              )}
              {showUsage && (
                <TableCell>
                  <MachineUsageCompact usage={machine.usage} now={now} />
                </TableCell>
              )}
              <TableCell className="whitespace-nowrap">
                <RelativeTime
                  value={machine.lastSeenAt}
                  now={now}
                  fallback={<span className="text-muted-foreground">{tTime("never")}</span>}
                  className={isStale(machine.lastSeenAt, now) ? "text-warning-text" : undefined}
                />
              </TableCell>
              <TableCell className="text-right whitespace-nowrap tabular-nums">
                {machine.sessionCount === null ? (
                  <span className="text-muted-foreground" title={t("table.sessionsHidden")}>
                    -
                  </span>
                ) : (
                  <Link
                    href={`/?machineId=${encodeURIComponent(machine.id)}`}
                    className="hover:underline"
                    title={t("table.sessionsHelp")}
                  >
                    {machine.sessionCount}
                  </Link>
                )}
              </TableCell>
              <TableCell>
                <MachineHealthBadge
                  health={machineHealth(machine, now)}
                  cloudKey={agent !== null}
                />
              </TableCell>
              <TableCell className="text-right">
                <MachineActions machine={machine} agent={agent} layout="menu" />
              </TableCell>
            </TableRow>
          );
        })}
      </TableBody>
    </Table>
  );
}
