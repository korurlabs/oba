"use client";

import { useRouter } from "next/navigation";
import { useTranslations } from "next-intl";
import { createRef, useMemo, useRef, useState, type ChangeEvent, type FormEvent } from "react";
import { flushSync } from "react-dom";
import type { z } from "zod";

import { Button } from "@oba/ui/sky/button";
import { Field, Input, Textarea } from "@oba/ui/sky/field";
import { LoadError } from "@oba/ui/sky/page-states";
import { SkillsApiError } from "@/lib/api/errors";

import { useSaveDuty, type useDuty } from "../hooks/use-duties";
import { createDutyRequestSchema, type DutyDetailResponse } from "../schemas";
import { DutyAgentField, DutyPersonField, DutyRepositoryField } from "./duty-choice-field";
import { DutyStatusBadge, useDutyErrorText, useDutyTimes } from "./duty-parts";

/** Every field as the person typed it, so also the numbers are texts. */
type Values = z.input<ReturnType<typeof createDutyRequestSchema>>;
type FieldName = keyof Values;

/** A new duty starts no work on tickets until a person raises the number. */
const NEW_DUTY: Values = {
  name: "",
  goal: "",
  agentUserId: "",
  namedUserId: "",
  repositoryId: "",
  workflowName: "",
  startTime: "",
  maxRunsPerDay: "1",
  maxTicketStartsPerWeek: "0",
};

function valuesOf(duty: DutyDetailResponse): Values {
  return {
    name: duty.name,
    goal: duty.goal,
    agentUserId: duty.agent.id,
    namedUserId: duty.namedUser.id,
    repositoryId: duty.repository.id,
    workflowName: duty.workflowName,
    startTime: duty.startTime,
    maxRunsPerDay: String(duty.maxRunsPerDay),
    maxTicketStartsPerWeek: String(duty.maxTicketStartsPerWeek),
  };
}

/** The controls in the order on screen, in which the first refused field takes the focus. */
const createControls = () => ({
  name: createRef<HTMLInputElement>(),
  goal: createRef<HTMLTextAreaElement>(),
  agentUserId: createRef<HTMLSelectElement>(),
  namedUserId: createRef<HTMLSelectElement>(),
  repositoryId: createRef<HTMLSelectElement>(),
  workflowName: createRef<HTMLInputElement>(),
  startTime: createRef<HTMLInputElement>(),
  maxRunsPerDay: createRef<HTMLInputElement>(),
  maxTicketStartsPerWeek: createRef<HTMLInputElement>(),
});

/** The duty changed since it was read, or another save of it ran at the same moment. */
const isOlderCopy = (error: unknown) =>
  error instanceof SkillsApiError && (error.code === "SKL_DTY_002" || error.code === "GEN_STA_001");

export type DutyFormProps = {
  /** The duty to change; without one the form creates a duty. */
  duty?: DutyDetailResponse;
  /** Reads the duty again, once a save was refused because another person changed it. */
  reload?: ReturnType<typeof useDuty>["refetch"];
};

/** Creates a standing duty or changes one, and opens its page once it is saved. */
export function DutyForm({ duty, reload }: DutyFormProps) {
  const t = useTranslations("duties");
  const router = useRouter();
  const save = useSaveDuty();
  const errorText = useDutyErrorText();
  const timesOf = useDutyTimes();
  const schema = useMemo(() => createDutyRequestSchema(t), [t]);
  // Holds the duty as it was on opening: a save with the version of a newer one would
  // overwrite changes that the person has not seen.
  const [opened, setOpened] = useState(duty);
  const [values, setValues] = useState(duty ? valuesOf(duty) : NEW_DUTY);
  const [issues, setIssues] = useState<Partial<Record<FieldName, string>>>({});
  const [controls] = useState(createControls);
  const [refusal, setRefusal] = useState<unknown>(null);
  const [loading, setLoading] = useState(false);
  const [loadFailure, setLoadFailure] = useState<Error | null>(null);
  // Set while a save or a load runs: a second press can come before the next render.
  const busy = useRef(false);
  const refusalRef = useRef<HTMLDivElement>(null);

  const change = (field: FieldName, value: string) => {
    setValues((current) => ({ ...current, [field]: value }));
    setIssues((current) => ({ ...current, [field]: undefined }));
  };
  const typed = <Name extends FieldName>(field: Name) => ({
    ref: controls[field],
    value: values[field],
    "aria-invalid": issues[field] !== undefined,
    onChange: (event: ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) =>
      change(field, event.target.value),
  });
  const chosen = (field: "agentUserId" | "namedUserId" | "repositoryId") => ({
    selectRef: controls[field],
    value: values[field],
    error: issues[field],
    onChange: (id: string) => change(field, id),
  });

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (busy.current) return;
    const parsed = schema.safeParse(values);
    if (!parsed.success) {
      const found: typeof issues = {};
      for (const { path, message } of parsed.error.issues) found[path[0] as FieldName] ??= message;
      setIssues(found);
      const first = (Object.keys(controls) as FieldName[]).find((field) => found[field]);
      if (first) controls[first].current?.focus();
      return;
    }
    busy.current = true;
    setRefusal(null);
    setLoadFailure(null);
    // Callbacks of this call, which are dropped once the form is gone: a late answer
    // must not move a person who has left.
    save.mutate(
      { duty: opened, data: parsed.data },
      {
        // `busy` stays set, so nothing is sent again while the next page opens.
        onSuccess: (answer) => {
          const id = opened?.id ?? answer.data?.id;
          router.push(id === undefined ? "/duties" : `/duties/${encodeURIComponent(id)}`);
        },
        onError: (error) => {
          busy.current = false;
          // Rendered at once, so the focus lands on a container that holds the refusal.
          flushSync(() => setRefusal(error));
          refusalRef.current?.focus();
        },
      }
    );
  };

  const loadNewVersion = async (read: NonNullable<typeof reload>) => {
    if (busy.current) return;
    busy.current = true;
    setLoading(true);
    setLoadFailure(null);
    try {
      const { data, error } = await read();
      const newer = data?.data;
      // The error comes first: after a failure the result still holds the older duty.
      if (error !== null || !newer) {
        setLoadFailure(error ?? new Error(t("loadError")));
        return;
      }
      flushSync(() => {
        setOpened(newer);
        setValues(valuesOf(newer));
        setIssues({});
        setRefusal(null);
      });
      // The pressed button is gone with the refusal.
      controls.name.current?.focus();
    } finally {
      busy.current = false;
      setLoading(false);
    }
  };

  const timeIsValid = schema.shape.startTime.safeParse(values.startTime).success;
  const loadProblem =
    loadFailure === null ? [] : [t("form.conflict.loadFailed", { reason: errorText(loadFailure) })];
  const wide = "md:col-span-2";
  return (
    <div className="flex max-w-3xl flex-col gap-4">
      <form noValidate onSubmit={submit} className="grid gap-4 md:grid-cols-2">
        <div className={`flex flex-col items-start gap-2 ${wide}`}>
          {opened && <DutyStatusBadge status={opened.status} />}
          <p className="text-sm">{t(opened ? "form.editNote" : "form.createNote")}</p>
        </div>
        <Field label={t("fields.name")} error={issues.name} className={wide}>
          <Input {...typed("name")} />
        </Field>
        <Field
          label={t("fields.goal")}
          hint={t("form.goalHint")}
          error={issues.goal}
          className={wide}
        >
          {/* Grows with its text: whoever saves approves every line, so none may be out of view. */}
          <Textarea className="field-sizing-content min-h-64" {...typed("goal")} />
        </Field>
        <DutyAgentField {...chosen("agentUserId")} opened={opened?.agent} />
        <DutyPersonField {...chosen("namedUserId")} opened={opened?.namedUser} />
        <DutyRepositoryField {...chosen("repositoryId")} opened={opened?.repository} />
        <Field
          label={t("fields.workflow")}
          hint={t("form.workflowHint")}
          error={issues.workflowName}
        >
          <Input autoCapitalize="none" spellCheck={false} {...typed("workflowName")} />
        </Field>
        <Field
          label={t("form.startTime")}
          hint={timeIsValid ? timesOf(values.startTime).daily : t("form.startTimeHint")}
          error={issues.startTime}
        >
          <Input type="time" {...typed("startTime")} />
        </Field>
        <Field label={t("fields.runsPerDay")} error={issues.maxRunsPerDay}>
          <Input inputMode="numeric" {...typed("maxRunsPerDay")} />
        </Field>
        <Field
          label={t("fields.ticketStartsPerWeek")}
          hint={t("form.ticketStartsHint")}
          error={issues.maxTicketStartsPerWeek}
        >
          <Input inputMode="numeric" {...typed("maxTicketStartsPerWeek")} />
        </Field>
        <div className={wide}>
          <Button type="submit" disabled={save.isPending || save.isSuccess || loading}>
            {t(opened ? "form.save" : "form.create")}
          </Button>
        </div>
      </form>
      {/* Outside the form: the button of LoadError has no type, so inside it would submit,
          and Enter in a field would press it and replace the typed text. */}
      <div ref={refusalRef} tabIndex={-1}>
        {refusal !== null &&
          (reload && isOlderCopy(refusal) ? (
            <LoadError
              title={t("form.conflict.title")}
              message={[t("form.conflict.description"), ...loadProblem].join(" ")}
              onRetry={() => void loadNewVersion(reload)}
              retryLabel={t("form.conflict.load")}
            />
          ) : (
            <p className="text-error text-sm break-words" role="alert">
              {errorText(refusal)}
            </p>
          ))}
      </div>
    </div>
  );
}
