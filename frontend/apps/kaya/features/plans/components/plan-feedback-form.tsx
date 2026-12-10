"use client";

import { useMemo, useState, type Ref } from "react";
import { useTranslations } from "next-intl";

import { Button } from "@oba/ui/sky/button";
import { Field, Textarea } from "@oba/ui/sky/field";

import { useGiveFeedback } from "../hooks/use-plans";
import {
  PLAN_LIMITS,
  createPlanFeedbackRequestSchema,
  type PlanFeedbackDecision,
  type PlanKind,
} from "../schemas";
import { feedbackDecisions, planRefusalText } from "./plan-detail-data";
import { rangeText, type LineRange } from "./line-selection";

export type PlanFeedbackFormProps = {
  planId: string;
  /** An agent plan's decisions queue an agent run, which changes what the form offers. */
  kind: PlanKind;
  versionNumber: number;
  isLatestVersion: boolean;
  canApprove: boolean;
  /** The lines the feedback is anchored to; null for feedback on the whole plan. */
  range: LineRange | null;
  /** Up to 500 characters of the selected lines. */
  quote?: string;
  /** Runs after the feedback was stored, such as to clear the line selection. */
  onSaved?: () => void;
  onCancel?: () => void;
  textareaRef?: Ref<HTMLTextAreaElement>;
};

/**
 * Feedback on one version: request changes, comment or approve, each with the
 * reviewer's words. The server decides; a refusal is shown in the form in
 * plain words and the plan reloads, since it often means a newer version.
 */
export function PlanFeedbackForm({
  planId,
  kind,
  versionNumber,
  isLatestVersion,
  canApprove,
  range,
  quote,
  onSaved,
  onCancel,
  textareaRef,
}: PlanFeedbackFormProps) {
  const t = useTranslations("plans");
  const tApi = useTranslations("apiErrors");
  const schema = useMemo(() => createPlanFeedbackRequestSchema(t), [t]);
  const give = useGiveFeedback();
  const [comment, setComment] = useState("");
  const [error, setError] = useState<string | null>(null);
  const decisions = feedbackDecisions(kind, canApprove, isLatestVersion);

  const submit = async (decision: PlanFeedbackDecision) => {
    const parsed = schema.safeParse({
      versionNumber,
      decision,
      comment,
      lineStart: range?.start,
      lineEnd: range?.end,
      quote: range === null || quote === undefined || quote === "" ? undefined : quote,
    });
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message ?? t("feedbackForm.checkInput"));
      return;
    }
    setError(null);
    try {
      await give.mutateAsync({ planId, data: parsed.data });
      setComment("");
      onSaved?.();
    } catch (failure: unknown) {
      setError(planRefusalText(t, tApi, failure, "feedback", kind));
    }
  };

  return (
    <form
      onSubmit={(event) => {
        event.preventDefault();
        void submit("COMMENT");
      }}
      className="flex flex-col gap-2"
      aria-label={
        range === null
          ? t("feedbackForm.onPlan")
          : t("feedbackForm.onRange", { range: rangeText(t, range) })
      }
    >
      {range !== null && (
        <p className="text-muted-foreground text-xs">
          {t("feedbackForm.rangeOfVersion", { range: rangeText(t, range), version: versionNumber })}
        </p>
      )}
      <Field
        label={t(range === null ? "feedbackForm.onPlan" : "feedbackForm.onLines")}
        hint={t(kind === "AGENT" ? "feedbackForm.hintAgent" : "feedbackForm.hint", {
          max: String(PLAN_LIMITS.commentMax),
        })}
      >
        <Textarea
          ref={textareaRef}
          value={comment}
          maxLength={PLAN_LIMITS.commentMax}
          onChange={(event) => setComment(event.target.value)}
        />
      </Field>
      {!isLatestVersion && (
        <p className="text-muted-foreground text-xs">{t("feedbackForm.olderVersion")}</p>
      )}
      {error !== null && (
        <p className="text-error text-sm" role="alert">
          {error}
        </p>
      )}
      <div className="flex flex-wrap gap-2">
        {decisions.map((decision: PlanFeedbackDecision) => (
          <Button
            key={decision}
            type="button"
            size="sm"
            variant={decision === "COMMENT" ? "outline" : "default"}
            disabled={give.isPending}
            onClick={() => void submit(decision)}
          >
            {t(`feedbackForm.decision.${decision}`)}
          </Button>
        ))}
        {onCancel && (
          <Button type="button" size="sm" variant="ghost" onClick={onCancel}>
            {t("feedbackForm.cancel")}
          </Button>
        )}
      </div>
    </form>
  );
}
