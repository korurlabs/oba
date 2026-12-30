"use client";

import Link from "next/link";
import { useState, type ReactNode } from "react";
import { ArrowLeft } from "lucide-react";
import { useTranslations } from "next-intl";

import { Badge } from "@oba/ui/sky/badge";
import { RepositoryLink, SessionLink, UserLink } from "@/components/common";
import { Button } from "@oba/ui/sky/button";
import { ConfirmDialog } from "@/components/ui/confirm-dialog";
import { Card, CardContent, CardHeader, CardTitle } from "@oba/ui/sky/card";
import { NativeSelect } from "@oba/ui/sky/field";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { EmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@oba/ui/sky/tabs";
import { AgentChatInputs } from "@/features/agent-runs/components/agent-chat-inputs";
import { TicketCell } from "@/features/agent-runs/components/runs-page";
import { FileDiff } from "@/features/changes/components/diff-view";
import { Markdown } from "@/components/common/markdown";
import { describeError } from "@/lib/api/error-text";
import { ERROR_CODES, SkillsApiError } from "@/lib/api/errors";
import { dateTimeText } from "@/lib/format-time";
import { handoffSection, parseHandoff } from "@/lib/handoff";
import { useIdentity } from "@/lib/identity/identity-context";

import { usePlan, usePlanDiff, usePlanVersion, useWithdrawFeedback } from "../hooks/use-plans";
import type {
  PlanDetailResponse,
  PlanFeedbackResponse,
  PlanHandoffResponse,
  PlanKind,
  PlanSessionResponse,
  PlanVersionSummaryResponse,
} from "../schemas";
import {
  agentDecisionNote,
  mayWithdraw,
  planRefusalText,
  sessionTitleOf,
  versionLabel,
} from "./plan-detail-data";
import { planUserIsAgent } from "./plan-data";
import { PlanDocument } from "./plan-document";
import { PlanFeedbackForm } from "./plan-feedback-form";
import { PlanPack } from "./plan-pack";
import { PlanReviewBadge } from "./plan-review-badge";
import { HandoffStatusBadge, PlanOutlineView } from "./plan-outline-view";
import { rangeText } from "./line-selection";

function Meta({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex min-w-0 flex-col gap-0.5">
      <dt className="text-muted-foreground text-xs">{label}</dt>
      <dd className="text-sm break-words">{children}</dd>
    </div>
  );
}

/**
 * Whether feedback has reached a session, and which one. An agent plan's
 * decision reaches its agent with the run it queues, and its comments stay
 * in Skills, so no session receives either.
 */
function DeliveryState({
  feedback,
  kind,
  latestSession,
}: {
  feedback: PlanFeedbackResponse;
  kind: PlanKind;
  latestSession: PlanSessionResponse | null | undefined;
}) {
  const t = useTranslations("plans.feedbackList");
  const tPlans = useTranslations("plans");
  const tTime = useTranslations("time");
  if (kind === "AGENT") {
    return feedback.decision === "COMMENT" ? null : (
      <span className="text-muted-foreground text-xs">{t("sentToAgent")}</span>
    );
  }
  if (feedback.deliveredAt == null) {
    return <span className="text-muted-foreground text-xs">{t("waitingForSession")}</span>;
  }
  const time = dateTimeText(tTime, feedback.deliveredAt);
  const sessionId = feedback.deliveredSessionId;
  return (
    <span className="text-muted-foreground text-xs">
      {sessionId
        ? t.rich("deliveredTo", {
            time,
            session: () => (
              <SessionLink
                sessionId={sessionId}
                title={sessionTitleOf(tPlans, sessionId, latestSession)}
                startedAt={null}
              />
            ),
          })
        : t("deliveredToSession", { time })}
    </span>
  );
}

function WithdrawButton({
  planId,
  kind,
  feedback,
}: {
  planId: string;
  kind: PlanKind;
  feedback: PlanFeedbackResponse;
}) {
  const t = useTranslations("plans");
  const tApi = useTranslations("apiErrors");
  const withdraw = useWithdrawFeedback();
  return (
    <ConfirmDialog
      trigger={
        <Button size="xs" variant="ghost">
          {t("feedbackList.withdraw")}
        </Button>
      }
      title={t("feedbackList.withdrawTitle")}
      description={
        <p>{t(kind === "AGENT" ? "feedbackList.withdrawAgent" : "feedbackList.withdrawSession")}</p>
      }
      confirmLabel={t("feedbackList.withdraw")}
      destructive
      onConfirm={async () => {
        try {
          await withdraw.mutateAsync({ planId, feedbackId: feedback.id });
        } catch (failure: unknown) {
          throw new Error(planRefusalText(t, tApi, failure, "withdraw", kind));
        }
      }}
    />
  );
}

export type PlanFeedbackListProps = {
  planId: string;
  kind: PlanKind;
  feedback: readonly PlanFeedbackResponse[];
  /** The version on screen; feedback given on another is marked with its version. */
  shownVersion: number;
  userId: string;
  /** The session of the latest version, whose title names a delivery to it. */
  latestSession?: PlanSessionResponse | null;
};

/** Every feedback of the plan, newest first, with its delivery and the reviewer's own withdraw. */
export function PlanFeedbackList({
  planId,
  kind,
  feedback,
  shownVersion,
  userId,
  latestSession = null,
}: PlanFeedbackListProps) {
  const t = useTranslations("plans");
  const tTime = useTranslations("time");
  if (feedback.length === 0) {
    return <p className="text-muted-foreground text-sm">{t("feedbackList.empty")}</p>;
  }
  return (
    <ol className="flex flex-col gap-3">
      {[...feedback].reverse().map((item: PlanFeedbackResponse) => (
        <li key={item.id} className="flex flex-col gap-1.5 rounded-md border p-3">
          <div className="flex flex-wrap items-center gap-2 text-sm">
            <UserLink
              userId={item.reviewer.id}
              name={item.reviewer.name}
              agent={item.reviewer.userKind === "AGENT"}
              className="font-medium"
            />
            <span>{t(`feedbackList.decision.${item.decision}`)}</span>
            {item.versionNumber !== shownVersion && (
              <Badge variant="muted">
                {t("feedbackList.onVersion", { version: item.versionNumber })}
              </Badge>
            )}
            <span className="text-muted-foreground text-xs">
              {dateTimeText(tTime, item.createdAt)}
            </span>
            {mayWithdraw(item, userId, kind) && (
              <WithdrawButton planId={planId} kind={kind} feedback={item} />
            )}
          </div>
          {item.lineStart != null && item.lineEnd != null && (
            <p className="text-muted-foreground text-xs">
              {rangeText(t, { start: item.lineStart, end: item.lineEnd })}
            </p>
          )}
          {item.quote && (
            <blockquote className="text-muted-foreground border-l-2 pl-2 font-mono text-xs break-words whitespace-pre-wrap">
              {item.quote}
            </blockquote>
          )}
          {item.comment && (
            <p className="text-sm break-words whitespace-pre-wrap">{item.comment}</p>
          )}
          <DeliveryState feedback={item} kind={kind} latestSession={latestSession} />
        </li>
      ))}
    </ol>
  );
}

/** The planning handoff that names this spec: its status, open items and next step. */
export function PlanningHandoffPanel({ handoff }: { handoff: PlanHandoffResponse }) {
  const t = useTranslations("plans.handoff");
  const parsed = parseHandoff(handoff.content);
  const open = handoffSection(parsed, "Open questions and items");
  const next = handoffSection(parsed, "Next step");
  return (
    <Card className="gap-3" aria-label={t("title")}>
      <CardHeader>
        <CardTitle className="flex flex-wrap items-center gap-2 text-base">
          {t("title")}
          <HandoffStatusBadge status={handoff.status ?? parsed.status} />
        </CardTitle>
        <code className="text-muted-foreground font-mono text-xs break-all">{handoff.path}</code>
      </CardHeader>
      <CardContent className="flex flex-col gap-4">
        <section className="flex flex-col gap-1.5">
          <h3 className="text-sm font-semibold">{t("openItems")}</h3>
          {open ? (
            <Markdown source={open} />
          ) : (
            <p className="text-muted-foreground text-sm">{t("none")}</p>
          )}
        </section>
        <section className="flex flex-col gap-1.5">
          <h3 className="text-sm font-semibold">{t("nextStep")}</h3>
          {next ? (
            <Markdown source={next} />
          ) : (
            <p className="text-muted-foreground text-sm">{t("none")}</p>
          )}
        </section>
      </CardContent>
    </Card>
  );
}

/** The planning handoff of the plan's feature, when the detail names one that is loaded. */
export function planningHandoff(plan: PlanDetailResponse): PlanHandoffResponse | null {
  if (!plan.planningHandoffPath) return null;
  return (
    plan.handoffs.find(
      (handoff: PlanHandoffResponse) => handoff.path === plan.planningHandoffPath
    ) ?? null
  );
}

function VersionTabs({ plan, version }: { plan: PlanDetailResponse; version: number }) {
  const t = useTranslations("plans.detail");
  const tOutline = useTranslations("plans.outline");
  const tApi = useTranslations("apiErrors");
  const identity = useIdentity();
  // Below admin the API returns only handoffs of sessions the viewer may read,
  // so a unit without one may still have a handoff in a colleague's session.
  const ownHandoffsOnly = plan.kind === "SPEC" && !identity.can("ADMIN");
  const [tab, setTab] = useState("outline");
  const content = usePlanVersion(plan.id, version);
  const diff = usePlanDiff(plan.id, tab === "changes" ? version : undefined);
  const text = content.data?.data?.content;
  const isLatest = version === plan.latestVersionNumber;
  const anchored = new Set<number>();
  for (const item of plan.feedback) {
    if (item.versionNumber !== version || item.lineStart == null || item.lineEnd == null) continue;
    for (let line = item.lineStart; line <= item.lineEnd; line += 1) anchored.add(line);
  }

  const body = (render: (source: string) => ReactNode) => {
    if (content.error !== null && text === undefined) {
      return (
        <LoadError
          title={t("versionLoadFailed")}
          message={describeError(tApi, content.error)}
          onRetry={() => void content.refetch()}
        />
      );
    }
    if (text === undefined) return <TableLoading label={t("versionLoading")} />;
    return render(text);
  };

  const changes = () => {
    if (version === 1) {
      return (
        <EmptyState title={t("firstVersionTitle")} description={t("firstVersionDescription")} />
      );
    }
    const unifiedDiff = diff.data?.data?.diff;
    if (diff.error !== null && unifiedDiff === undefined) {
      return (
        <LoadError
          title={t("changesLoadFailed")}
          message={describeError(tApi, diff.error)}
          onRetry={() => void diff.refetch()}
        />
      );
    }
    if (unifiedDiff === undefined) return <TableLoading label={t("changesLoading")} />;
    if (unifiedDiff === "") {
      return (
        <EmptyState
          title={t("noChangeTitle")}
          description={t("noChangeDescription", { version })}
        />
      );
    }
    return (
      <FileDiff
        file={{
          path: plan.path ?? (plan.kind === "AGENT" ? "agent-plan.md" : "session-plan.md"),
          change: "MODIFIED",
          binary: false,
          unifiedDiff,
        }}
      />
    );
  };

  return (
    <Tabs value={tab} onValueChange={setTab}>
      <TabsList>
        <TabsTrigger value="outline">{t("tabOutline")}</TabsTrigger>
        <TabsTrigger value="document">{t("tabDocument")}</TabsTrigger>
        <TabsTrigger value="changes">{t("tabChanges")}</TabsTrigger>
      </TabsList>
      <TabsContent value="outline" className="flex flex-col gap-2">
        {ownHandoffsOnly && (
          <p className="text-muted-foreground text-sm">{tOutline("ownHandoffsOnly")}</p>
        )}
        {body((source: string) => (
          <PlanOutlineView kind={plan.kind} content={source} handoffs={plan.handoffs} />
        ))}
      </TabsContent>
      <TabsContent value="document" className="flex flex-col gap-2">
        <p className="text-muted-foreground text-sm">{t("documentHint")}</p>
        {body((source: string) => (
          <PlanDocument
            key={version}
            content={source}
            anchoredLines={anchored}
            renderForm={({ range, quote, clear, textareaRef }) => (
              <PlanFeedbackForm
                planId={plan.id}
                kind={plan.kind}
                versionNumber={version}
                isLatestVersion={isLatest}
                canApprove={plan.canApprove}
                range={range}
                quote={quote}
                onSaved={clear}
                onCancel={clear}
                textareaRef={textareaRef}
              />
            )}
          />
        ))}
      </TabsContent>
      <TabsContent value="changes">{changes()}</TabsContent>
    </Tabs>
  );
}

function PlanView({ plan }: { plan: PlanDetailResponse }) {
  const t = useTranslations("plans");
  const tTime = useTranslations("time");
  const identity = useIdentity();
  // Null follows the latest version, so a new capture shows without choosing it.
  const [chosen, setChosen] = useState<number | null>(null);
  const version = chosen ?? plan.latestVersionNumber;
  const planning = planningHandoff(plan);
  const session = plan.latestSession;
  // The response is not parsed, so the schema's default does not apply: an API
  // released before chat input leaves the field out while the two roll out.
  const chatInputs = plan.chatInputs ?? [];

  return (
    <div className="flex flex-col gap-6">
      <PageHeading
        title={plan.title}
        back={{ href: "/plans", label: t("detail.allPlans") }}
        description={
          <div className="mt-2 flex flex-col gap-3">
            <div className="flex flex-wrap items-center gap-2">
              <Badge variant="secondary">{t(`kind.${plan.kind}`)}</Badge>
              <PlanReviewBadge state={plan.reviewState} />
            </div>
            {plan.path && (
              <code className="text-muted-foreground font-mono text-sm break-all">{plan.path}</code>
            )}
            <dl className="grid grid-cols-2 gap-x-6 gap-y-2 sm:grid-cols-3 lg:grid-cols-6">
              <Meta label={t("fields.repository")}>
                <RepositoryLink repositoryId={plan.repository.id} name={plan.repository.name} />
              </Meta>
              <Meta label={t("fields.pack")}>
                <PlanPack pack={plan.pack} spec={plan.kind === "SPEC"} />
              </Meta>
              <Meta label={t("fields.user")}>
                <UserLink
                  userId={plan.user.id}
                  name={plan.user.name}
                  agent={planUserIsAgent(plan)}
                />
              </Meta>
              {plan.kind === "AGENT" ? (
                <Meta label={t("fields.ticket")}>
                  <TicketCell
                    run={{
                      ticketKey: plan.ticketKey,
                      ticketId: plan.ticketId,
                      boardId: plan.ticketBoardId,
                    }}
                  />
                </Meta>
              ) : (
                <>
                  <Meta label={t("fields.latestSession")}>
                    {session ? (
                      <>
                        <SessionLink
                          sessionId={session.sessionId}
                          title={session.title}
                          startedAt={null}
                        />{" "}
                        <span className="text-muted-foreground">
                          {t(session.ended ? "detail.sessionEnded" : "detail.sessionNotEnded")}
                        </span>
                      </>
                    ) : (
                      t("detail.sessionDeleted")
                    )}
                  </Meta>
                  <Meta label={t("fields.branch")}>
                    {session?.branch ?? t("detail.branchUnknown")}
                  </Meta>
                </>
              )}
              <Meta label={t("fields.updated")}>{dateTimeText(tTime, plan.lastChangedAt)}</Meta>
            </dl>
          </div>
        }
      />

      <div className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_20rem]">
        <div className="flex min-w-0 flex-col gap-4">
          <label className="flex max-w-xl flex-col gap-1.5 text-sm">
            <span className="font-medium">{t("detail.version")}</span>
            <NativeSelect
              value={version}
              onChange={(event) => {
                const number = Number(event.target.value);
                setChosen(number === plan.latestVersionNumber ? null : number);
              }}
            >
              {[...plan.versions].reverse().map((entry: PlanVersionSummaryResponse) => (
                <option key={entry.number} value={entry.number}>
                  {versionLabel(t, tTime, entry, plan.latestSession)}
                  {entry.number === plan.latestVersionNumber ? ` ${t("detail.latest")}` : ""}
                </option>
              ))}
            </NativeSelect>
          </label>
          <VersionTabs plan={plan} version={version} />
        </div>
        {(planning !== null || chatInputs.length > 0) && (
          <aside className="flex flex-col gap-4">
            {planning !== null && <PlanningHandoffPanel handoff={planning} />}
            <AgentChatInputs inputs={chatInputs} />
          </aside>
        )}
      </div>

      <section className="flex flex-col gap-3" aria-labelledby="feedback-title">
        <h2 id="feedback-title">{t("detail.feedbackTitle")}</h2>
        {agentDecisionNote(t, plan) !== null && (
          <p className="text-muted-foreground text-sm">{agentDecisionNote(t, plan)}</p>
        )}
        <PlanFeedbackForm
          planId={plan.id}
          kind={plan.kind}
          versionNumber={version}
          isLatestVersion={version === plan.latestVersionNumber}
          canApprove={plan.canApprove}
          range={null}
        />
        <PlanFeedbackList
          planId={plan.id}
          kind={plan.kind}
          feedback={plan.feedback}
          shownVersion={version}
          userId={identity.me.id}
          latestSession={plan.latestSession}
        />
      </section>
    </div>
  );
}

/**
 * One plan: its outline, its numbered document with line feedback, the
 * changes of each version, its feedback with delivery state, and the
 * planning handoff of its feature. The server's answers decide what the
 * viewer may do; Approve shows only with `canApprove`.
 */
export function PlanDetail({ planId }: { planId: string }) {
  const t = useTranslations("plans.detail");
  const tApi = useTranslations("apiErrors");
  const plan = usePlan(planId);
  const detail = plan.data?.data;
  if (plan.error !== null && detail === undefined) {
    const gone = plan.error instanceof SkillsApiError && plan.error.code === ERROR_CODES.NOT_FOUND;
    return (
      <div className="flex flex-col gap-4">
        <BackLink />
        <LoadError
          title={t(gone ? "notFound" : "loadFailed")}
          message={describeError(tApi, plan.error)}
          onRetry={() => void plan.refetch()}
        />
      </div>
    );
  }
  if (!detail) return <TableLoading label={t("loading")} />;
  return <PlanView plan={detail} />;
}

function BackLink() {
  const t = useTranslations("plans.detail");
  return (
    <Link
      href="/plans"
      className="text-muted-foreground hover:text-foreground flex w-fit items-center gap-1 text-sm"
    >
      <ArrowLeft className="size-4" aria-hidden />
      {t("allPlans")}
    </Link>
  );
}
