"use client";

import Link from "next/link";
import { useTranslations } from "next-intl";

import { Badge } from "@oba/ui/sky/badge";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";
import { accountPlanText } from "@/lib/claude-plan";
import { ageText } from "@/lib/format-time";

import type { MachineAgent, MachineResponse } from "../schemas";
import { MachineActions } from "./machine-actions";
import { cloudKeyAgent } from "./machine-text";
import { MachineUsageCompact } from "./machine-usage";

function Missing() {
  const t = useTranslations("machines");
  return <span className="text-muted-foreground">{t("notReported")}</span>;
}

/** No agents: the list is not needed, may not be read by the viewer, or is still loading. */
const NO_AGENTS: ReadonlyMap<string, MachineAgent> = new Map();

export type MachinesTableProps = {
  machines: readonly MachineResponse[];
  now: number;
  /**
   * The organization's agents by user id, which mark the cloud keys among the
   * machines that leave out their user's kind.
   */
  agents?: ReadonlyMap<string, MachineAgent>;
};

/**
 * One row per machine: name with its Claude Code version, user, account with
 * its subscription, usage, last seen, sessions and status, with the actions
 * the viewer may take in a row menu. An agent's machine is shown as the
 * agent's cloud key, with the agent as its user. Every cell holds at most two
 * short lines, so rows keep one height; a long name, email or subscription is
 * cut and shown whole on hover.
 */
export function MachinesTable({ machines, now, agents = NO_AGENTS }: MachinesTableProps) {
  const t = useTranslations("machines");
  const tTime = useTranslations("time");
  const tPlan = useTranslations("claudePlan");
  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>{t("table.name")}</TableHead>
          <TableHead>{t("table.user")}</TableHead>
          <TableHead>{t("table.account")}</TableHead>
          <TableHead>{t("table.usage")}</TableHead>
          <TableHead>{t("table.lastSeen")}</TableHead>
          <TableHead className="text-right">{t("table.sessions")}</TableHead>
          <TableHead>{t("table.status")}</TableHead>
          <TableHead className="w-10">
            <span className="sr-only">{t("table.actions")}</span>
          </TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {machines.map((machine: MachineResponse) => {
          const email = machine.account?.accountEmail;
          const plan = accountPlanText(tPlan, machine.account);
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
                    href={`/machines/${machine.id}`}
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
                {agent === null ? (
                  (machine.userDisplayName ?? machine.userId)
                ) : (
                  <div className="flex flex-col">
                    <span>{agent.name}</span>
                    <span className="text-muted-foreground text-xs">{t("table.agent")}</span>
                  </div>
                )}
              </TableCell>
              <TableCell>
                {machine.account ? (
                  <div className="flex max-w-64 flex-col">
                    {email ? (
                      <span className="truncate" title={email}>
                        {email}
                      </span>
                    ) : (
                      <Missing />
                    )}
                    {plan !== null && (
                      <span className="text-muted-foreground truncate text-xs" title={plan}>
                        {plan}
                      </span>
                    )}
                  </div>
                ) : (
                  <Missing />
                )}
              </TableCell>
              <TableCell>
                <MachineUsageCompact usage={machine.usage} now={now} />
              </TableCell>
              <TableCell className="whitespace-nowrap">
                {ageText(tTime, machine.lastSeenAt, now)}
              </TableCell>
              <TableCell className="text-right whitespace-nowrap tabular-nums">
                {machine.sessionCount === null ? (
                  <span className="text-muted-foreground">-</span>
                ) : (
                  <Link href={`/?machineId=${machine.id}`} className="hover:underline">
                    {machine.sessionCount}
                  </Link>
                )}
              </TableCell>
              <TableCell>
                <Badge variant={machine.status === "ACTIVE" ? "success" : "muted"}>
                  {t(machine.status === "ACTIVE" ? "active" : "retired")}
                </Badge>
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
