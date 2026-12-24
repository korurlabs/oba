"use client";

import { useMemo, useState, type FormEvent, type ReactNode } from "react";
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
import { Field, Input, NativeSelect, Textarea } from "@oba/ui/sky/field";
import { useRepositories } from "@/features/sessions/hooks/use-sessions";
import { describeError } from "@/lib/api/error-text";

import { useCreateLesson, useUpdateLesson } from "../hooks/use-lessons";
import {
  LESSON_LIMITS,
  createLessonRequestSchema,
  type LessonDetailResponse,
  type LessonRequest,
} from "../schemas";
import { repositoryChoices } from "./lesson-data";

type LessonFormProps = {
  lesson: LessonDetailResponse | undefined;
  pending: boolean;
  /** Saves the lesson; a refusal comes back through `onRefused` while the form stays open. */
  onSave: (data: LessonRequest, onRefused: (failure: unknown) => void) => void;
  onCancel: () => void;
};

/** Mounted only while the dialog is open, so each opening starts from the lesson as it is now. */
function LessonForm({ lesson, pending, onSave, onCancel }: LessonFormProps) {
  const t = useTranslations("lessons");
  const tRoot = useTranslations();
  const tApi = useTranslations("apiErrors");
  const schema = useMemo(() => createLessonRequestSchema(t), [t]);
  const repositories = useRepositories();
  const [title, setTitle] = useState(lesson?.title ?? "");
  const [body, setBody] = useState(lesson?.body ?? "");
  const [repositoryId, setRepositoryId] = useState(lesson?.repository?.id ?? "");
  const [error, setError] = useState<string | null>(null);

  const submit = (event: FormEvent) => {
    event.preventDefault();
    const parsed = schema.safeParse({
      title,
      body,
      repositoryId: repositoryId === "" ? null : repositoryId,
    });
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message ?? t("form.checkValues"));
      return;
    }
    setError(null);
    onSave(parsed.data, (failure: unknown) => setError(describeError(tApi, failure)));
  };

  return (
    <form onSubmit={submit} className="flex flex-col gap-4">
      <DialogHeader>
        <DialogTitle>{lesson ? t("form.editTitle") : t("list.newLesson")}</DialogTitle>
        <DialogDescription className="sr-only">{t("form.description")}</DialogDescription>
      </DialogHeader>
      <Field label={t("fields.title")}>
        <Input
          value={title}
          maxLength={LESSON_LIMITS.titleMax}
          autoFocus
          onChange={(event) => setTitle(event.target.value)}
        />
      </Field>
      <Field label={t("form.text")}>
        <Textarea
          value={body}
          maxLength={LESSON_LIMITS.bodyMax}
          rows={10}
          placeholder={t("form.textPlaceholder")}
          onChange={(event) => setBody(event.target.value)}
        />
      </Field>
      <Field label={t("fields.repository")}>
        <NativeSelect
          value={repositoryId}
          onChange={(event) => setRepositoryId(event.target.value)}
        >
          <option value="">{t("organizationWide")}</option>
          {repositoryChoices(
            repositories.data?.data ?? [],
            lesson?.repository,
            t("deletedRepository")
          ).map((choice) => (
            <option key={choice.id} value={choice.id}>
              {choice.name}
            </option>
          ))}
        </NativeSelect>
      </Field>
      {repositories.error !== null && (
        <p className="text-warning-text text-sm" role="status">
          {t("form.repositoriesFailed", { reason: describeError(tApi, repositories.error) })}
        </p>
      )}
      {error !== null && (
        <p className="text-error text-sm" role="alert">
          {error}
        </p>
      )}
      <DialogFooter>
        <Button type="button" variant="outline" onClick={onCancel} disabled={pending}>
          {t("cancel")}
        </Button>
        <Button type="submit" disabled={pending}>
          {lesson ? tRoot("save") : t("form.create")}
        </Button>
      </DialogFooter>
    </form>
  );
}

export type LessonFormDialogProps = {
  /** The lesson to edit; without one the dialog creates a new lesson. */
  lesson?: LessonDetailResponse;
  trigger: ReactNode;
};

/**
 * Writes a new lesson or edits one in place. The server decides who may save
 * and refuses an archived repository; the dialog stays open and shows the
 * refusal, which is why it cannot close while a save runs.
 */
export function LessonFormDialog({ lesson, trigger }: LessonFormDialogProps) {
  const create = useCreateLesson();
  const update = useUpdateLesson();
  const [open, setOpen] = useState(false);
  const pending = create.isPending || update.isPending;

  const save = (data: LessonRequest, onRefused: (failure: unknown) => void) => {
    const callbacks = { onSuccess: () => setOpen(false), onError: onRefused };
    if (lesson) update.mutate({ lessonId: lesson.id, data }, callbacks);
    else create.mutate(data, callbacks);
  };

  return (
    <Dialog
      open={open}
      onOpenChange={(next: boolean) => {
        if (next || !pending) setOpen(next);
      }}
    >
      <DialogTrigger asChild>{trigger}</DialogTrigger>
      <DialogContent>
        <LessonForm
          lesson={lesson}
          pending={pending}
          onSave={save}
          onCancel={() => setOpen(false)}
        />
      </DialogContent>
    </Dialog>
  );
}
