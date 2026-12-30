"use client";

import Link from "next/link";
import { useTranslations } from "next-intl";
import type { ReactNode } from "react";
import { MessagesSquare } from "lucide-react";

import { Alert, AlertDescription, AlertTitle } from "@oba/ui/sky/alert";
import { Button } from "@oba/ui/sky/button";
import {
  Card,
  CardAction,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@oba/ui/sky/card";
import { InfoTip } from "@oba/ui/sky/info-tip";
import { PageHeading } from "@oba/ui/sky/page-heading";
import {
  AccountLink,
  accountHref,
  RelativeTime,
  RepositoryLink,
  SessionLink,
  UserLink,
} from "@/components/common";
import { organizationPlanText } from "@/features/accounts/components/account-text";
import { useSessions } from "@/features/sessions/hooks/use-sessions";
import type { SessionListResponse } from "@/features/sessions/schemas";
import { ERROR_CODES, SkillsApiError } from "@/lib/api/errors";
import { describeError } from "@/lib/api/error-text";
import { ageText, dateTimeText, exactDateTimeText } from "@/lib/format-time";
import { EmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";
import { useNow } from "@/lib/use-now";
import { cn } from "@/lib/utils";

import { useAgents, useMachine } from "../hooks/use-machines";
import type { MachineToken } from "../schemas";
import { MachineActions } from "./machine-actions";
import {
  healthLabel,
  isStale,
  machineHealth,
  tokenDaysLeft,
  TOKEN_EXPIRY_WARNING_DAYS,
  type MachineHealth,
} from "./machine-health";
import { MachineHealthBadge } from "./machine-health-badge";
import { agentsByUserId, cloudKeyAgent, needsAgentList } from "./machine-text";
import { MachineUsage } from "./machine-usage";
import { NoAccount, OwnerMembershipBadge } from "./machines-table";
import { USAGE_TICK_MS } from "./usage-data";

function Row({ label, children }: { label: ReactNode; children: ReactNode }) {
  return (
    <div className="grid grid-cols-1 gap-1 py-2 sm:grid-cols-[12rem_1fr] sm:gap-4">
      <dt className="text-muted-foreground text-sm">{label}</dt>
      <dd className="min-w-0 text-sm break-words">{children}</dd>
    </div>
  );
}

function Missing() {
  const t = useTranslations("machines");
  return <span className="text-muted-foreground">{t("notReported")}</span>;
}

function orMissing(value: string | null | undefined): ReactNode {
  return value ?? <Missing />;
}

/** When the token stops working: a countdown while it is valid, in red once it expired. */
function TokenExpiry({ token, now }: { token: MachineToken; now: number }) {
  const t = useTranslations("machines");
  const tTime = useTranslations("time");
  const days = tokenDaysLeft(token.expiresAt, now);
  const exact = exactDateTimeText(tTime, token.expiresAt);
  if (days === null) {
    return (
      <span className="text-error font-medium" title={exact}>
        {t("detail.expired", { age: ageText(tTime, token.expiresAt, now).toLowerCase() })}
      </span>
    );
  }
  return (
    <span className={cn(days < TOKEN_EXPIRY_WARNING_DAYS && "text-warning-text")} title={exact}>
      {t("detail.expiresIn", { date: dateTimeText(tTime, token.expiresAt), days })}
    </span>
  );
}

/**
 * What stops the machine from recording and who can fix it, for a machine
 * that records nothing. Only its owner may create a new token for a person's
 * machine, because a new token is a working credential of that person; an
 * admin creates a new key for an agent.
 */
function HealthAlert({
  health,
  cloudKey,
  owner,
}: {
  health: MachineHealth;
  cloudKey: boolean;
  owner: string;
}) {
  const t = useTranslations("machines");
  if (health.kind === "noToken" || health.kind === "tokenExpired") {
    return (
      <Alert variant="destructive">
        <AlertTitle>{healthLabel(t, health, cloudKey)}</AlertTitle>
        <AlertDescription>
          {cloudKey ? t("detail.fixAdmin") : t("detail.fixOwner", { owner })}
        </AlertDescription>
      </Alert>
    );
  }
  if (health.kind === "waiting") {
    return (
      <Alert>
        <AlertTitle>{healthLabel(t, health, cloudKey)}</AlertTitle>
        <AlertDescription>
          {t("detail.waitingHelp", { credential: cloudKey ? "key" : "token" })}
        </AlertDescription>
      </Alert>
    );
  }
  return null;
}

/** How many of the machine's newest sessions the page lists before "All sessions". */
const RECENT_SESSIONS = 5;

/**
 * The machine's newest sessions, so an admin sees what it did without leaving
 * the page. Shown only when the viewer may read the owner's sessions.
 */
function RecentSessions({ machineId, now }: { machineId: string; now: number }) {
  const t = useTranslations("machines.detail");
  const tApi = useTranslations("apiErrors");
  const sessions = useSessions({ machineId, page: 1, amount: RECENT_SESSIONS });
  const rows = sessions.data?.data ?? null;
  let body: ReactNode;
  if (sessions.error !== null && rows === null) {
    body = (
      <LoadError
        title={t("sessionsLoadFailed")}
        message={describeError(tApi, sessions.error)}
        onRetry={() => void sessions.refetch()}
      />
    );
  } else if (rows === null) {
    body = <TableLoading label={t("sessionsLoading")} />;
  } else if (rows.length === 0) {
    body = <p className="text-muted-foreground text-sm">{t("noSessions")}</p>;
  } else {
    body = (
      <Table>
        <TableHeader>
          <TableRow>
            <TableHead>{t("session")}</TableHead>
            <TableHead>{t("repository")}</TableHead>
            <TableHead>{t("lastActivity")}</TableHead>
          </TableRow>
        </TableHeader>
        <TableBody>
          {rows.map((session: SessionListResponse) => (
            <TableRow key={session.id}>
              <TableCell className="max-w-72">
                <SessionLink
                  sessionId={session.sessionId}
                  title={session.title}
                  startedAt={session.startedAt}
                  className="block truncate"
                />
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <RepositoryLink repositoryId={session.repositoryId} name={session.repositoryName} />
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <RelativeTime value={session.lastEventAt ?? session.startedAt} now={now} />
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    );
  }
  return (
    <Card>
      <CardHeader>
        <CardTitle>{t("recentSessions")}</CardTitle>
        <CardAction>
          <Link
            href={`/?machineId=${encodeURIComponent(machineId)}`}
            className="text-primary text-xs font-medium hover:underline"
          >
            {t("allSessions")}
          </Link>
        </CardAction>
      </CardHeader>
      <CardContent>{body}</CardContent>
    </Card>
  );
}

/**
 * One machine: its health, owner, what it reported, its token, the Claude
 * limits of its account and its actions. An agent's machine is shown as the
 * agent's cloud key.
 */
export function MachineDetail({ machineId }: { machineId: string }) {
  const t = useTranslations("machines");
  const tAccounts = useTranslations("accounts");
  const tPlan = useTranslations("claudePlan");
  const tLinks = useTranslations("entityLinks");
  const tApi = useTranslations("apiErrors");
  const tTime = useTranslations("time");
  const machine = useMachine(machineId);
  const data = machine.data?.data ?? null;
  const fallback = data !== null && needsAgentList([data]);
  const agents = useAgents({ enabled: fallback });
  const now = useNow(USAGE_TICK_MS);

  if (machine.error !== null && data === null) {
    if (
      machine.error instanceof SkillsApiError &&
      machine.error.status === 404 &&
      machine.error.code === ERROR_CODES.NOT_FOUND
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
        message={describeError(tApi, machine.error)}
        onRetry={() => void machine.refetch()}
      />
    );
  }
  if (data === null) return <TableLoading label={t("detail.loading")} />;

  const agent = cloudKeyAgent(data, agentsByUserId(agents.data?.data ?? []));
  const cloudKey = agent !== null;
  const ownerName = agent?.name ?? data.userDisplayName;
  const owner = (
    <UserLink userId={data.userId} name={ownerName} agent={cloudKey} className="text-foreground" />
  );
  const health = machineHealth(data, now);
  return (
    <div className="flex flex-col gap-6">
      <PageHeading
        title={
          agent === null
            ? data.machineName
            : t("detail.cloudKeyTitle", { agent: agent.name, name: data.machineName })
        }
        back={{ href: "/machines", label: t("page.title") }}
        description={
          <div className="flex flex-wrap items-center gap-2">
            <MachineHealthBadge health={health} cloudKey={cloudKey} />
            {agent === null ? (
              <p className="text-muted-foreground">
                {t.rich("detail.machineOf", {
                  user: ownerName ?? tLinks("unknownUser"),
                  name: () => owner,
                })}
              </p>
            ) : (
              <p className="text-muted-foreground">
                {t.rich("detail.cloudKeyOf", { agent: agent.name, name: () => owner })}
              </p>
            )}
            <OwnerMembershipBadge machine={data} />
          </div>
        }
        actions={
          <>
            {/* A hidden count means the sessions are not the viewer's to read, so the wall would show none. */}
            {data.sessionCount !== null && (
              <Button asChild variant="outline" size="sm">
                <Link href={`/?machineId=${data.id}`}>
                  <MessagesSquare aria-hidden />
                  {t("detail.sessions", { count: data.sessionCount })}
                </Link>
              </Button>
            )}
            <MachineActions machine={data} agent={agent} />
          </>
        }
      />
      {fallback && agents.error !== null && (
        <p className="text-warning-text text-sm" role="status">
          {t("detail.agentsFailed", { reason: describeError(tApi, agents.error) })}
        </p>
      )}
      <HealthAlert health={health} cloudKey={cloudKey} owner={ownerName ?? tLinks("unknownUser")} />
      <div className="grid gap-6 lg:grid-cols-[1fr_20rem]">
        <div className="flex flex-col gap-6">
          <Card>
            <CardHeader>
              <CardTitle>{t("detail.details")}</CardTitle>
            </CardHeader>
            <CardContent>
              <dl className="divide-y">
                <Row label={t("detail.version")}>{orMissing(data.claudeCodeVersion)}</Row>
                <Row label={t("table.account")}>
                  {data.account ? (
                    <AccountLink accountId={data.account.id} label={data.account.accountEmail} />
                  ) : (
                    <NoAccount lastSeenAt={data.lastSeenAt} />
                  )}
                </Row>
                <Row label={t("detail.plan")}>
                  {data.account ? (
                    organizationPlanText(tAccounts, tPlan, data.account)
                  ) : (
                    <Missing />
                  )}
                </Row>
                <Row label={t("table.lastSeen")}>
                  {data.lastSeenAt ? (
                    <span className={cn(isStale(data.lastSeenAt, now) && "text-warning-text")}>
                      {`${ageText(tTime, data.lastSeenAt, now)} (${dateTimeText(tTime, data.lastSeenAt)})`}
                    </span>
                  ) : (
                    t("detail.never")
                  )}
                </Row>
                <Row label={t("detail.registered")}>{dateTimeText(tTime, data.createdAt)}</Row>
              </dl>
            </CardContent>
          </Card>
          <Card>
            <CardHeader>
              <CardTitle>{t(cloudKey ? "detail.key" : "detail.token")}</CardTitle>
            </CardHeader>
            <CardContent>
              {data.token ? (
                <dl className="divide-y">
                  <Row label={t(cloudKey ? "detail.key" : "detail.token")}>
                    {t.rich("detail.tokenPrefix", {
                      prefix: data.token.tokenPrefix,
                      code: (chunks) => <code className="font-mono">{chunks}</code>,
                    })}
                  </Row>
                  <Row label={t("detail.issued")}>{dateTimeText(tTime, data.token.createdAt)}</Row>
                  <Row
                    label={
                      <span className="inline-flex items-center gap-1">
                        {t("detail.lastUsed")}
                        <InfoTip label={t("detail.lastUsedHelp")}>
                          {t("detail.lastUsedHelp")}
                        </InfoTip>
                      </span>
                    }
                  >
                    <RelativeTime
                      value={data.token.lastUsedAt}
                      now={now}
                      fallback={t("detail.never")}
                    />
                  </Row>
                  <Row label={t("detail.expires")}>
                    <TokenExpiry token={data.token} now={now} />
                  </Row>
                </dl>
              ) : (
                <p className="text-muted-foreground text-sm">
                  {t(cloudKey ? "detail.noKey" : "detail.noToken")}
                </p>
              )}
            </CardContent>
          </Card>
        </div>
        <Card className="self-start">
          <CardHeader>
            <CardTitle>{t("detail.usageTitle")}</CardTitle>
            <CardDescription>{t("detail.usageDescription")}</CardDescription>
          </CardHeader>
          <CardContent className="flex flex-col gap-4">
            <MachineUsage usage={data.usage} now={now} linkMachines />
            {data.account && (
              <Button asChild variant="outline" size="sm" className="w-fit">
                <Link href={accountHref(data.account.id)}>{t("detail.openAccount")}</Link>
              </Button>
            )}
          </CardContent>
        </Card>
      </div>
      {data.sessionCount !== null && <RecentSessions machineId={data.id} now={now} />}
    </div>
  );
}
