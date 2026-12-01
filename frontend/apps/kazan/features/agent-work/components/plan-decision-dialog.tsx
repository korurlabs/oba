"use client";

import { useId, useState, type FormEvent } from "react";
import { useTranslations } from "next-intl";
import { Loader2 } from "lucide-react";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { useDecideAgentPlan } from "../hooks/use-agent-work";
import {
  AgentPlanDecision,
  agentPlanDecisionFormSchema,
  PLAN_DECISION_COMMENT_MAX,
  type AgentPlanDecisionFormValues,
  type AgentPlanResponse,
} from "../schemas";
import { AgentWorkError } from "./agent-work-error";

export interface PlanDecisionDialogProps {
  boardId: string;
  ticketId: string;
  /** The plan version decided on; the dialog is closed while it is null. */
  plan: AgentPlanResponse | null;
  decision: AgentPlanDecision;
  onClose: () => void;
}

/**
 * Confirms a decision on the newest PROPOSED plan version. A rejection needs
 * a comment, which the agent reads before it writes the next version. The
 * dialog stays open on a refusal and shows it, so nothing typed is lost.
 */
export function PlanDecisionDialog({ boardId, ticketId, plan, decision, onClose }: PlanDecisionDialogProps) {
  const t = useTranslations("agentWork");
  const decide = useDecideAgentPlan(boardId, ticketId);
  const close = () => {
    decide.reset();
    onClose();
  };

  return (
    <Dialog open={plan !== null} onOpenChange={(open) => !open && !decide.isPending && close()}>
      <DialogContent className="sm:max-w-[520px]">
        {plan && (
          <>
            <DialogHeader>
              <DialogTitle>
                {decision === AgentPlanDecision.APPROVE
                  ? t("decision.approveTitle", { version: plan.versionNumber })
                  : t("decision.rejectTitle", { version: plan.versionNumber })}
              </DialogTitle>
              <DialogDescription>
                {decision === AgentPlanDecision.APPROVE
                  ? t("decision.approveDescription")
                  : t("decision.rejectDescription")}
              </DialogDescription>
            </DialogHeader>
            <PlanDecisionForm
              key={`${plan.id}-${decision}`}
              decision={decision}
              isPending={decide.isPending}
              error={decide.isError ? decide.error : null}
              onCancel={close}
              onSubmit={(values) =>
                decide.mutate(
                  {
                    planId: plan.id,
                    versionNumber: plan.versionNumber,
                    decision: values.decision,
                    comment: values.comment === "" ? undefined : values.comment,
                  },
                  { onSuccess: close },
                )
              }
            />
          </>
        )}
      </DialogContent>
    </Dialog>
  );
}

export interface PlanDecisionFormProps {
  decision: AgentPlanDecision;
  isPending: boolean;
  /** The refusal of the last attempt, shown above the buttons. */
  error: Error | null;
  onCancel: () => void;
  /** Receives the trimmed comment; an empty one means none. */
  onSubmit: (values: AgentPlanDecisionFormValues) => void;
}

/** The comment field and the confirm button of a plan decision. */
export function PlanDecisionForm({ decision, isPending, error, onCancel, onSubmit }: PlanDecisionFormProps) {
  const t = useTranslations("agentWork");
  const commentId = useId();
  const [comment, setComment] = useState("");
  const [submitted, setSubmitted] = useState(false);
  const isReject = decision === AgentPlanDecision.REJECT;

  const parsed = agentPlanDecisionFormSchema.safeParse({ decision, comment });
  const issue = parsed.success ? undefined : parsed.error.issues[0]?.message;
  const showIssue = submitted && issue !== undefined;

  const handleSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setSubmitted(true);
    if (parsed.success && !isPending) onSubmit(parsed.data);
  };

  return (
    <form className="flex flex-col gap-4" onSubmit={handleSubmit} noValidate>
      <div className="flex flex-col gap-2">
        <Label htmlFor={commentId}>{isReject ? t("decision.commentLabel") : t("decision.commentOptionalLabel")}</Label>
        <Textarea
          id={commentId}
          value={comment}
          onChange={(event) => setComment(event.target.value)}
          placeholder={t("decision.commentPlaceholder")}
          maxLength={PLAN_DECISION_COMMENT_MAX}
          rows={4}
          required={isReject}
          disabled={isPending}
          aria-invalid={showIssue}
          aria-describedby={showIssue ? `${commentId}-error` : undefined}
        />
        {showIssue && (
          <p id={`${commentId}-error`} className="text-destructive text-sm">
            {issue === "decision.commentTooLong"
              ? t("decision.commentTooLong", { max: PLAN_DECISION_COMMENT_MAX })
              : t("decision.commentRequired")}
          </p>
        )}
      </div>

      {error && <AgentWorkError error={error} action="decide" title={t("decision.failed")} />}

      <DialogFooter>
        <Button type="button" variant="ghost" onClick={onCancel} disabled={isPending}>
          {t("decision.cancel")}
        </Button>
        <Button type="submit" variant={isReject ? "destructive" : "default"} disabled={isPending}>
          {isPending ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}
          {isReject ? t("decision.confirmReject") : t("decision.confirmApprove")}
        </Button>
      </DialogFooter>
    </form>
  );
}
