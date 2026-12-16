"use client";

import Link from "next/link";
import { useTranslations } from "next-intl";
import type { ReactNode } from "react";
import { MessagesSquare } from "lucide-react";

import { Badge } from "@oba/ui/sky/badge";
import { Button } from "@oba/ui/sky/button";
import { Card, CardContent, CardHeader, CardTitle } from "@oba/ui/sky/card";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { ERROR_CODES, KayaApiError } from "@/lib/api/errors";
import { describeError } from "@/lib/api/error-text";
import { ageText, dateTimeText } from "@/lib/format-time";
import { EmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { useNow } from "@/lib/use-now";

import { useAgents, useMachine } from "../hooks/use-machines";
import { MachineActions } from "./machine-actions";
import {
  accountSubscriptionText,
  agentsByUserId,
  cloudKeyAgent,
  needsAgentList,
} from "./machine-text";
import { MachineUsage } from "./machine-usage";
import { USAGE_TICK_MS } from "./usage-data";

function Row({ label, children }: { label: string; children: ReactNode }) {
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

/**
 * One machine: what it reported, its token, its usage and its actions. An
 * agent's machine is shown as the agent's cloud key.
 */
export function MachineDetail({ machineId }: { machineId: string }) {
  const t = useTranslations("machines");
  const tApi = useTranslations("apiErrors");
  const tTime = useTranslations("time");
  const machine = useMachine(machineId);
  const data = machine.data?.data ?? null;
  const fallback = data !== null && needsAgentList([data]);
  const agents = useAgents({ enabled: fallback });
  const now = useNow(USAGE_TICK_MS);

  if (machine.error !== null && data === null) {
    if (
      machine.error instanceof KayaApiError &&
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

  const subscription = accountSubscriptionText(data.account);
  const agent = cloudKeyAgent(data, agentsByUserId(agents.data?.data ?? []));
  return (
    <div className="flex flex-col gap-6">
      <PageHeading
        title={data.machineName}
        back={{ href: "/machines", label: t("page.title") }}
        description={
          <div className="flex flex-wrap items-center gap-2">
            <Badge variant={data.status === "ACTIVE" ? "success" : "muted"}>
              {t(data.status === "ACTIVE" ? "active" : "retired")}
            </Badge>
            {agent === null ? (
              <p className="text-muted-foreground">
                {t.rich("detail.machineOf", {
                  user: data.userDisplayName ?? data.userId,
                  name: (chunks) => <span className="text-foreground">{chunks}</span>,
                })}
              </p>
            ) : (
              <p className="text-muted-foreground">
                {t.rich("detail.cloudKeyOf", {
                  agent: agent.name,
                  name: (chunks) => <span className="text-foreground">{chunks}</span>,
                })}
              </p>
            )}
          </div>
        }
        actions={
          <>
            {data.sessionCount === null ? (
              // The sessions are not the viewer's to read, so the wall would show none.
              <span className="text-muted-foreground inline-flex items-center gap-2 text-sm">
                <MessagesSquare className="size-4" aria-hidden />
                {t("detail.sessions", { count: "-" })}
              </span>
            ) : (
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
      <div className="grid gap-6 lg:grid-cols-[1fr_20rem]">
        <Card>
          <CardHeader>
            <CardTitle>{t("detail.details")}</CardTitle>
          </CardHeader>
          <CardContent>
            <dl className="divide-y">
              <Row label={t("detail.version")}>{orMissing(data.claudeCodeVersion)}</Row>
              <Row label={t("table.account")}>{orMissing(data.account?.accountEmail)}</Row>
              <Row label={t("detail.subscription")}>{orMissing(subscription)}</Row>
              <Row label={t("table.lastSeen")}>
                {data.lastSeenAt
                  ? `${ageText(tTime, data.lastSeenAt, now)} (${dateTimeText(tTime, data.lastSeenAt)})`
                  : t("detail.never")}
              </Row>
              <Row label={t(agent === null ? "detail.token" : "detail.key")}>
                {data.token ? (
                  <span>
                    {t.rich("detail.tokenState", {
                      prefix: data.token.tokenPrefix,
                      lastUsed: ageText(tTime, data.token.lastUsedAt, now).toLowerCase(),
                      expires: dateTimeText(tTime, data.token.expiresAt),
                      code: (chunks) => <code className="font-mono">{chunks}</code>,
                    })}
                  </span>
                ) : (
                  <span className="text-muted-foreground">
                    {t(agent === null ? "detail.noToken" : "detail.noKey")}
                  </span>
                )}
              </Row>
              <Row label={t("detail.registered")}>{dateTimeText(tTime, data.createdAt)}</Row>
            </dl>
          </CardContent>
        </Card>
        <Card>
          <CardHeader>
            <CardTitle>{t("table.usage")}</CardTitle>
          </CardHeader>
          <CardContent>
            <MachineUsage usage={data.usage} now={now} />
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
