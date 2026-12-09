"use client";

import { useState, type FormEvent } from "react";
import { useTranslations } from "next-intl";

import { Button } from "@oba/ui/sky/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from "@oba/ui/sky/dialog";
import { Field, Textarea } from "@oba/ui/sky/field";
import { describeError } from "@/lib/api/error-text";
import { firstIssue } from "@/lib/forms";

import { useDecideLesson } from "../hooks/use-lessons";
import {
  LESSON_LIMITS,
  createLessonDecisionRequestSchema,
  type LessonDecision,
  type LessonStatus,
} from "../schemas";
import { decisionChoices } from "./lesson-data";

/** The words of a decision, a group of the `lessons.decision` messages. */
type DecisionText = "approve" | "approveAgain" | "reject" | "retire";

/** The words of each decision; approving an approved lesson only restarts its recurrence count. */
function decisionText(decision: LessonDecision, status: LessonStatus): DecisionText {
  if (decision === "REJECT") return "reject";
  if (decision === "RETIRE") return "retire";
  return status === "APPROVED" ? "approveAgain" : "approve";
}

type DecisionDialogProps = {
  lessonId: string;
  decision: LessonDecision;
  text: DecisionText;
};

/** Approve with an optional reason, or reject or retire with a required one. */
function DecisionDialog({ lessonId, decision, text }: DecisionDialogProps) {
  const t = useTranslations("lessons");
  const tForms = useTranslations("forms");
  const tApi = useTranslations("apiErrors");
  const decide = useDecideLesson();
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    const parsed = createLessonDecisionRequestSchema(t).safeParse({ decision, reason });
    if (!parsed.success) {
      setError(firstIssue(tForms, parsed.error));
      return;
    }
    setError(null);
    try {
      await decide.mutateAsync({ lessonId, data: parsed.data });
      setOpen(false);
      setReason("");
    } catch (failure: unknown) {
      setError(describeError(tApi, failure));
    }
  };

  return (
    <Dialog
      open={open}
      onOpenChange={(next: boolean) => {
        if (!next && decide.isPending) return;
        setOpen(next);
        if (!next) setError(null);
      }}
    >
      <DialogTrigger asChild>
        <Button size="sm" variant={decision === "APPROVE" ? "default" : "outline"}>
          {t(`decision.${text}.button`)}
        </Button>
      </DialogTrigger>
      <DialogContent>
        <form onSubmit={(event) => void submit(event)} className="flex flex-col gap-4">
          <DialogHeader>
            <DialogTitle>{t(`decision.${text}.title`)}</DialogTitle>
            <DialogDescription>{t(`decision.${text}.description`)}</DialogDescription>
          </DialogHeader>
          <Field
            label={t(`decision.${text}.reasonLabel`)}
            hint={t("decision.reasonHint", { max: LESSON_LIMITS.reasonMax })}
          >
            <Textarea
              value={reason}
              maxLength={LESSON_LIMITS.reasonMax}
              onChange={(event) => setReason(event.target.value)}
            />
          </Field>
          {error !== null && (
            <p className="text-error text-sm" role="alert">
              {error}
            </p>
          )}
          <DialogFooter>
            <Button
              type="button"
              variant="outline"
              onClick={() => setOpen(false)}
              disabled={decide.isPending}
            >
              {t("cancel")}
            </Button>
            <Button
              type="submit"
              variant={decision === "APPROVE" ? "default" : "destructive"}
              disabled={decide.isPending}
            >
              {t(`decision.${text}.button`)}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}

/**
 * The decisions the lesson's status allows, each behind a dialog. The caller
 * shows them only with `canDecide`; the server still refuses anyone else.
 */
export function LessonDecisionButtons({
  lessonId,
  status,
}: {
  lessonId: string;
  status: LessonStatus;
}) {
  return decisionChoices(status).map((decision: LessonDecision) => (
    <DecisionDialog
      key={decision}
      lessonId={lessonId}
      decision={decision}
      text={decisionText(decision, status)}
    />
  ));
}
