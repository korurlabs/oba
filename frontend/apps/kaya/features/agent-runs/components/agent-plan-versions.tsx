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

import { kayaPlanId, plansNewestFirst, waitingPlan } from "../lib/agent-run-state";
import type { AgentPlanResponse } from "../schemas";
import { AGENT_PLANS_HREF, EARLIER_PLAN_BADGE } from "./agent-run-data";

/** Where a person approves the ticket's plan or requests changes. */
export function planReviewHref(plans: readonly AgentPlanResponse[]): string {
  const planId = kayaPlanId(plans);
  return planId === null ? AGENT_PLANS_HREF : `/plans/${encodeURIComponent(planId)}`;
}

/**
 * The plan versions the ticket's agent proposed, newest first, each with the
 * feedback people gave on it in Plans. A person decides on the newest one in
 * Plans, which offers Approve and Request changes to an admin or owner; this
 * page links there.
 */
export function AgentPlanVersions({ plans }: { plans: readonly AgentPlanResponse[] }) {
  const planId = kayaPlanId(plans);
  const detail = usePlan(planId ?? "");
  const { me } = useIdentity();
  if (plans.length === 0) return null;
  const waiting = waitingPlan(plans);
  const feedback = detail.data?.data?.feedback;
  return (
    <section className="flex flex-col gap-3" aria-labelledby="agent-plans-title">
      <div className="flex flex-wrap items-center gap-2">
        <h2 id="agent-plans-title">Plans</h2>
        <Button asChild size="sm" variant={waiting ? "default" : "outline"} className="ml-auto">
          <Link href={planReviewHref(plans)}>
            {waiting ? `Review plan v${waiting.versionNumber}` : "Open in Plans"}
          </Link>
        </Button>
      </div>
      {detail.error !== null && feedback === undefined && (
        <p className="text-warning-text text-sm" role="status">
          The feedback could not be loaded, so each version shows only its decision:{" "}
          {describeError(detail.error)}
        </p>
      )}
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
  const tPlans = useTranslations("plans");
  const state = plan.reviewState
    ? {
        label: tPlans(`reviewState.${plan.reviewState}`),
        variant: REVIEW_VARIANTS[plan.reviewState],
      }
    : EARLIER_PLAN_BADGE;
  const decider = [plan.decidedByFirstName, plan.decidedByLastName].filter(Boolean).join(" ");
  return (
    <article className="flex flex-col gap-3 rounded-md border p-3">
      <header className="flex flex-wrap items-center gap-2">
        <h3 className="text-sm font-semibold">Plan v{plan.versionNumber}</h3>
        <Badge variant={state.variant}>{state.label}</Badge>
        <span className="text-muted-foreground font-mono text-xs break-all">
          {plan.repositoryFullName}
        </span>
        <span className="text-muted-foreground text-xs">{dateTimeText(plan.createdAt)}</span>
      </header>
      {plan.ticketChanged && (
        <Alert>
          <AlertTitle>The ticket changed after this plan</AlertTitle>
          <AlertDescription>
            <p>
              The agent planned from the title and description below. Check that the plan still fits
              the ticket before you decide.
            </p>
            {plan.servedTitle && (
              <p>
                <span className="font-medium">Title the plan used: </span>
                {plan.servedTitle}
              </p>
            )}
            {plan.servedDescription && (
              <div>
                <p className="font-medium">Description the plan used:</p>
                <p className="break-words whitespace-pre-wrap">{plan.servedDescription}</p>
              </div>
            )}
          </AlertDescription>
        </Alert>
      )}
      <div className="flex flex-col gap-1">
        <p className="text-muted-foreground text-xs font-medium">Files it will change</p>
        {plan.fileScope.length === 0 ? (
          <p className="text-muted-foreground text-xs">No files named.</p>
        ) : (
          <ul aria-label="Files it will change" className="flex flex-col gap-0.5 font-mono text-xs">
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
              <p className="text-muted-foreground text-xs font-medium">Feedback</p>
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
                  ? `Decided by ${decider} on ${dateTimeText(plan.decidedAt)}`
                  : `Decided on ${dateTimeText(plan.decidedAt)}`}
              </p>
              {plan.decisionComment && (
                <p className="break-words whitespace-pre-wrap">
                  <span className="text-muted-foreground font-medium">Comment: </span>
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
