"use client";

import { useState, type FormEvent } from "react";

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
  lessonDecisionRequestSchema,
  type LessonDecision,
  type LessonStatus,
} from "../schemas";
import { decisionChoices } from "./lesson-data";

type DecisionText = {
  button: string;
  title: string;
  description: string;
  reasonLabel: string;
};

/** The words of each decision; approving an approved lesson only restarts its recurrence count. */
function decisionText(decision: LessonDecision, status: LessonStatus): DecisionText {
  if (decision === "REJECT") {
    return {
      button: "Reject",
      title: "Reject this lesson",
      description: "Agents never get it. It stays here with your reason.",
      reasonLabel: "Why it is rejected",
    };
  }
  if (decision === "RETIRE") {
    return {
      button: "Retire",
      title: "Retire this lesson",
      description:
        "Agents no longer get it from their next session. It stays here with your reason.",
      reasonLabel: "Why it is retired",
    };
  }
  if (status === "APPROVED") {
    return {
      button: "Approve again",
      title: "Approve this lesson again",
      description: "It stays approved and its recurrence count starts again from zero.",
      reasonLabel: "Reason (optional)",
    };
  }
  return {
    button: "Approve",
    title: "Approve this lesson",
    description: "Agents get it by title from their next session.",
    reasonLabel: "Reason (optional)",
  };
}

type DecisionDialogProps = {
  lessonId: string;
  decision: LessonDecision;
  text: DecisionText;
};

/** Approve with an optional reason, or reject or retire with a required one. */
function DecisionDialog({ lessonId, decision, text }: DecisionDialogProps) {
  const decide = useDecideLesson();
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    const parsed = lessonDecisionRequestSchema.safeParse({ decision, reason });
    if (!parsed.success) {
      setError(firstIssue(parsed.error));
      return;
    }
    setError(null);
    try {
      await decide.mutateAsync({ lessonId, data: parsed.data });
      setOpen(false);
      setReason("");
    } catch (failure: unknown) {
      setError(describeError(failure));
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
          {text.button}
        </Button>
      </DialogTrigger>
      <DialogContent>
        <form onSubmit={(event) => void submit(event)} className="flex flex-col gap-4">
          <DialogHeader>
            <DialogTitle>{text.title}</DialogTitle>
            <DialogDescription>{text.description}</DialogDescription>
          </DialogHeader>
          <Field
            label={text.reasonLabel}
            hint={`At most ${LESSON_LIMITS.reasonMax} characters; everyone in the organization reads it.`}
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
              Cancel
            </Button>
            <Button
              type="submit"
              variant={decision === "APPROVE" ? "default" : "destructive"}
              disabled={decide.isPending}
            >
              {text.button}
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
