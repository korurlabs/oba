"use client";

import Link from "next/link";
import { useTranslations } from "next-intl";

import { Alert, AlertDescription, AlertTitle } from "@oba/ui/sky/alert";
import { Badge } from "@oba/ui/sky/badge";
import { Button } from "@oba/ui/sky/button";
import { REVIEW_VARIANTS } from "@/features/plans/components/plan-data";
import { PlanFeedbackList } from "@/features/plans/components/plan-detail";
import { usePlan } from "@/features/plans/hooks/use-plans";
import type { PlanFeedbackResponse } from "@/features/plans/schemas";
import { describeError } from "@/lib/api/error-text";
import { dateTimeText } from "@/lib/format-time";
import { useIdentity } from "@/lib/identity/identity-context";

import { planVersionAnchor } from "../lib/agent-flow-status";
import { kayaPlanId, plansNewestFirst, waitingPlan } from "../lib/agent-run-state";
import type { AgentPlanResponse } from "../schemas";
import { AgentChatInputs } from "./agent-chat-inputs";
import { AGENT_PLANS_HREF } from "./agent-run-data";

/** Where a person approves the ticket's plan or requests changes. */
export function planReviewHref(plans: readonly AgentPlanResponse[]): string {
  const planId = kayaPlanId(plans);
  return planId === null ? AGENT_PLANS_HREF : `/plans/${encodeURIComponent(planId)}`;
}

/**
 * The plan versions the ticket's agent proposed, newest first, each with the
 * feedback people gave on it in Plans. A person decides on the newest one in
 * Plans, which offers Approve and Request changes to an admin or owner; this
 * page links there, and calls the link a review only for a reader who may decide.
 */
export function AgentPlanVersions({
  plans,
  canDecide,
}: {
  plans: readonly AgentPlanResponse[];
  /** The reader may approve the plan or request changes. */
  canDecide: boolean;
}) {
  const t = useTranslations("agentRuns.plans");
  const tApi = useTranslations("apiErrors");
  const planId = kayaPlanId(plans);
  const detail = usePlan(planId ?? "");
  const { me } = useIdentity();
  if (plans.length === 0) return null;
  const waiting = waitingPlan(plans);
  const feedback = detail.data?.data?.feedback;
  return (
    <section className="flex flex-col gap-3" aria-labelledby="agent-plans-title">
      <div className="flex flex-wrap items-center gap-2">
        <h2 id="agent-plans-title">{t("title")}</h2>
        <Button
          asChild
          size="sm"
          variant={waiting && canDecide ? "default" : "outline"}
          className="ml-auto"
        >
          <Link href={planReviewHref(plans)}>
            {waiting
              ? t(canDecide ? "review" : "view", { version: waiting.versionNumber })
              : t("openInPlans")}
          </Link>
        </Button>
      </div>
      {detail.error !== null && feedback === undefined && (
        <p className="text-warning-text text-sm" role="status">
          {t("feedbackFailed", { reason: describeError(tApi, detail.error) })}
        </p>
      )}
      <AgentChatInputs inputs={detail.data?.data?.chatInputs ?? []} />
      {plansNewestFirst(plans).map((plan: AgentPlanResponse) => (
        <PlanVersionView
          key={plan.id}
          plan={plan}
          feedback={feedback?.filter(
            (item: PlanFeedbackResponse) => item.versionNumber === plan.versionNumber
          )}
          userId={me.id}
        />
      ))}
    </section>
  );
}

/**
 * One plan version: its review state, the files it names, the feedback on it,
 * and the plan itself. Until the plan's feedback is read, the version shows
 * its decision and the decider's comment instead. The agent wrote the plan,
 * so it renders as preformatted text and never as HTML or Markdown that could
 * load images or links in the reviewer's browser.
 */
export function PlanVersionView({
  plan,
  feedback,
  userId,
}: {
  plan: AgentPlanResponse;
  /** The feedback on this version, oldest first; undefined while it is not read. */
  feedback: readonly PlanFeedbackResponse[] | undefined;
  userId: string;
}) {
  const t = useTranslations("agentRuns");
  const tPlans = useTranslations("plans");
  const tTime = useTranslations("time");
  // Only the newest version carries the plan's review state, which reads as it reads in Plans.
  const state = plan.reviewState
    ? {
        label: tPlans(`reviewState.${plan.reviewState}`),
        variant: REVIEW_VARIANTS[plan.reviewState],
      }
    : { label: t("superseded"), variant: "muted" as const };
  const decider = [plan.decidedByFirstName, plan.decidedByLastName].filter(Boolean).join(" ");
  return (
    <article
      id={planVersionAnchor(plan.versionNumber)}
      className="flex scroll-mt-4 flex-col gap-3 rounded-md border p-3"
    >
      <header className="flex flex-wrap items-center gap-2">
        <h3 className="text-sm font-semibold">
          {t("plans.version", { version: plan.versionNumber })}
        </h3>
        <Badge variant={state.variant}>{state.label}</Badge>
        <span className="text-muted-foreground font-mono text-xs break-all">
          {plan.repositoryFullName}
        </span>
        <span className="text-muted-foreground text-xs">{dateTimeText(tTime, plan.createdAt)}</span>
      </header>
      {plan.ticketChanged && (
        <Alert>
          <AlertTitle>{t("plans.ticketChangedTitle")}</AlertTitle>
          <AlertDescription>
            <p>{t("plans.ticketChanged")}</p>
            {plan.servedTitle && (
              <p>
                <span className="font-medium">{t("plans.servedTitle")} </span>
                {plan.servedTitle}
              </p>
            )}
            {plan.servedDescription && (
              <div>
                <p className="font-medium">{t("plans.servedDescription")}</p>
                <p className="break-words whitespace-pre-wrap">{plan.servedDescription}</p>
              </div>
            )}
          </AlertDescription>
        </Alert>
      )}
      <div className="flex flex-col gap-1">
        <p className="text-muted-foreground text-xs font-medium">{t("plans.files")}</p>
        {plan.fileScope.length === 0 ? (
          <p className="text-muted-foreground text-xs">{t("plans.noFiles")}</p>
        ) : (
          <ul aria-label={t("plans.files")} className="flex flex-col gap-0.5 font-mono text-xs">
            {plan.fileScope.map((path: string) => (
              <li key={path} className="break-all">
                {path}
              </li>
            ))}
          </ul>
        )}
      </div>
      {feedback !== undefined && plan.planId
        ? feedback.length > 0 && (
            <div className="flex flex-col gap-1">
              <p className="text-muted-foreground text-xs font-medium">{t("plans.feedback")}</p>
              <PlanFeedbackList
                planId={plan.planId}
                kind="AGENT"
                feedback={feedback}
                shownVersion={plan.versionNumber}
                userId={userId}
              />
            </div>
          )
        : plan.decidedAt && (
            <div className="flex flex-col gap-1 text-xs">
              <p className="text-muted-foreground">
                {decider
                  ? t("plans.decidedBy", { decider, time: dateTimeText(tTime, plan.decidedAt) })
                  : t("plans.decided", { time: dateTimeText(tTime, plan.decidedAt) })}
              </p>
              {plan.decisionComment && (
                <p className="break-words whitespace-pre-wrap">
                  <span className="text-muted-foreground font-medium">{t("plans.comment")} </span>
                  {plan.decisionComment}
                </p>
              )}
            </div>
          )}
      <pre className="bg-muted max-h-96 overflow-auto rounded-md p-3 font-mono text-xs break-words whitespace-pre-wrap">
        {plan.content}
      </pre>
    </article>
  );
}
