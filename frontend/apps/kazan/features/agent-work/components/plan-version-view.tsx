"use client";

import { useFormatter, useTranslations } from "next-intl";
import { AlertTriangle } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { InlineAlert } from "@/components/ui/inline-alert";
import { AgentPlanDecision, AgentPlanState, type AgentPlanResponse } from "../schemas";

const STATE_BADGE_VARIANT: Record<AgentPlanState, "default" | "secondary" | "destructive" | "outline"> = {
  PROPOSED: "default",
  APPROVED: "secondary",
  REJECTED: "destructive",
  SUPERSEDED: "outline",
};

const DECIDED_AT_FORMAT = { dateStyle: "medium", timeStyle: "short" } as const;

interface PlanVersionViewProps {
  plan: AgentPlanResponse;
  /** Set only on the newest PROPOSED version for an approver: opens the decision dialog. */
  onDecide?: (decision: AgentPlanDecision) => void;
}

/**
 * One plan version: its state, the files it names, the decision and its
 * comment, and the plan itself. The agent wrote the plan, so it renders as
 * preformatted text and never as HTML or Markdown that could load images or
 * links in the approver's browser.
 */
export function PlanVersionView({ plan, onDecide }: PlanVersionViewProps) {
  const t = useTranslations("agentWork");
  const format = useFormatter();
  const decider = [plan.decidedByFirstName, plan.decidedByLastName].filter(Boolean).join(" ");

  return (
    <article className="border-border space-y-3 border p-3">
      <header className="flex flex-wrap items-center gap-2">
        <h4 className="text-foreground text-sm font-semibold">{t("plans.version", { version: plan.versionNumber })}</h4>
        <Badge variant={STATE_BADGE_VARIANT[plan.state]}>{t(`plans.state.${plan.state}`)}</Badge>
        <span className="text-muted-foreground font-mono text-xs break-all">{plan.repositoryFullName}</span>
        {onDecide && (
          <span className="ml-auto flex gap-2">
            <Button type="button" size="sm" variant="outline" onClick={() => onDecide(AgentPlanDecision.REJECT)}>
              {t("plans.reject")}
            </Button>
            <Button type="button" size="sm" onClick={() => onDecide(AgentPlanDecision.APPROVE)}>
              {t("plans.approve")}
            </Button>
          </span>
        )}
      </header>

      {plan.ticketChanged && (
        <InlineAlert
          variant="warning"
          className="items-start"
          icon={<AlertTriangle />}
          description={
            <div className="space-y-1.5">
              <p className="text-foreground font-medium">{t("plans.ticketChanged.title")}</p>
              <p>{t("plans.ticketChanged.description")}</p>
              {plan.servedTitle && (
                <p className="text-foreground">
                  <span className="font-medium">{t("plans.ticketChanged.servedTitle")}: </span>
                  {plan.servedTitle}
                </p>
              )}
              {plan.servedDescription && (
                <div className="text-foreground">
                  <p className="font-medium">{t("plans.ticketChanged.servedDescription")}:</p>
                  <p className="break-words whitespace-pre-wrap">{plan.servedDescription}</p>
                </div>
              )}
            </div>
          }
        />
      )}

      <div className="space-y-1">
        <p className="text-muted-foreground text-xs font-medium">{t("plans.fileScope")}</p>
        {plan.fileScope.length === 0 ? (
          <p className="text-muted-foreground text-xs">{t("plans.noFileScope")}</p>
        ) : (
          <ul aria-label={t("plans.fileScope")} className="text-foreground space-y-0.5 font-mono text-xs">
            {plan.fileScope.map((path) => (
              <li key={path} className="break-all">
                {path}
              </li>
            ))}
          </ul>
        )}
      </div>

      {plan.decidedAt && (
        <div className="space-y-1 text-xs">
          <p className="text-muted-foreground">
            {decider
              ? t("plans.decided", { name: decider, time: format.dateTime(new Date(plan.decidedAt), DECIDED_AT_FORMAT) })
              : t("plans.decidedNoName", { time: format.dateTime(new Date(plan.decidedAt), DECIDED_AT_FORMAT) })}
          </p>
          {plan.decisionComment && (
            <p className="text-foreground break-words whitespace-pre-wrap">
              <span className="text-muted-foreground font-medium">{t("plans.decisionComment")}: </span>
              {plan.decisionComment}
            </p>
          )}
        </div>
      )}

      <pre className="bg-muted text-foreground max-h-96 overflow-auto p-3 font-mono text-xs break-words whitespace-pre-wrap">
        {plan.content}
      </pre>
    </article>
  );
}
