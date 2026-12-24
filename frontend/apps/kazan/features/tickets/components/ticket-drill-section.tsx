"use client";

import { useMemo, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { useQuery } from "@tanstack/react-query";
import { useFormContext, useWatch, type Control } from "react-hook-form";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import {
  SelectField as SharedSelectField,
  type SelectOption,
} from "@oba/shared/features/form/components";
import { SelectField, TextareaField, TextField } from "@/components/ui/form-fields";
import { listRunbooks } from "@/features/runbooks/api";
import { RUNBOOK_KEYS } from "@/features/runbooks/hooks/query-keys";
import { isRunbooksClosed } from "@/features/runbooks/lib/runbook-access";
import { runbookDetailHref } from "@/features/runbooks/lib/runbook-routes";
import { RunbookSortBy, type RunbookListParams } from "@/features/runbooks/schemas";
import { usePlaybookPicker } from "@/features/playbooks/hooks/use-playbook-picker";
import { playbookDetailHref } from "@/features/playbooks/lib/playbook-routes";
import {
  TICKET_DRILL_ABORT_CONDITIONS_MAX_LENGTH,
  TICKET_DRILL_ALLOWED_FAULTS_MAX_LENGTH,
  TICKET_DRILL_HYPOTHESIS_MAX_LENGTH,
  TICKET_DRILL_INTERVAL_MONTHS_MAX,
  TICKET_DRILL_INTERVAL_MONTHS_MIN,
  TICKET_DRILL_ROLLBACK_MAX_LENGTH,
  TICKET_DRILL_SCENARIO_MAX_LENGTH,
  TICKET_DRILL_SCOPE_MAX_LENGTH,
  TICKET_DRILL_SUCCESS_CRITERIA_MAX_LENGTH,
  TicketDrillOutcomeSchema,
  TicketDrillType,
  TicketDrillTypeSchema,
  type TicketDetailResponse,
  type TicketDrillChaosFormField,
  type TicketFormValues,
} from "../schemas";
import { drillFieldsClearedByType } from "../lib/ticket-drill-form";
import { PANEL_CONTROL_CLASS, PanelSection } from "./ticket-panel-section";
import { TicketKeyLink } from "./ticket-key-link";

/** Every runbook, by key: the picker searches them in the browser. */
const RUNBOOK_PICKER_PARAMS: RunbookListParams = {
  sortBy: RunbookSortBy.key,
  sortDirection: "asc",
};

const LINK_CLASS = "text-primary text-xs font-medium hover:underline";

/**
 * The five fields of a chaos experiment in request order, each with its
 * i18n key stem (`ticket.drill.<stem>`, `<stem>Placeholder`) and the most
 * characters the server stores.
 */
const CHAOS_FIELDS: readonly {
  name: TicketDrillChaosFormField;
  stem: string;
  maxLength: number;
}[] = [
  { name: "drillHypothesis", stem: "hypothesis", maxLength: TICKET_DRILL_HYPOTHESIS_MAX_LENGTH },
  { name: "drillScope", stem: "scope", maxLength: TICKET_DRILL_SCOPE_MAX_LENGTH },
  {
    name: "drillAllowedFaults",
    stem: "allowedFaults",
    maxLength: TICKET_DRILL_ALLOWED_FAULTS_MAX_LENGTH,
  },
  {
    name: "drillAbortConditions",
    stem: "abortConditions",
    maxLength: TICKET_DRILL_ABORT_CONDITIONS_MAX_LENGTH,
  },
  { name: "drillRollback", stem: "rollback", maxLength: TICKET_DRILL_ROLLBACK_MAX_LENGTH },
];

interface TicketDrillSectionProps {
  control: Control<TicketFormValues>;
  /** The saved ticket in edit mode; its stored runbook is listed and stays selectable. */
  ticket: TicketDetailResponse | null;
  disabled: boolean;
}

function linkLabel(item: { key?: string | null; title?: string | null }): string {
  return [item.key, item.title].filter(Boolean).join(" · ");
}

/** One labelled line of the saved drill's links. */
function LinkRow({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex min-w-0 items-baseline gap-2 text-xs">
      <span className="text-muted-foreground w-28 shrink-0">{label}</span>
      <span className="flex min-w-0 flex-wrap gap-x-2 gap-y-1">{children}</span>
    </div>
  );
}

/**
 * The Drill section of the ticket's properties panel, shown while the type is
 * DRILL: the drill type, the interval to the next drill ticket, and what the
 * type asks for: the runbook a procedure test follows, the playbook a
 * response exercise works, or the five fields that state a chaos experiment,
 * under an optional playbook whose response the experiment puts under test.
 * A change of drill type empties the fields the new type does not take,
 * because the server refuses them. The control the drill exercises is the
 * ticket's own control field. For a saved drill the section also takes the
 * outcome, which the server requires before the ticket is Done, and links the
 * stored runbook or playbook and the previous and next tickets of the series.
 *
 * The runbook and playbook lists are not loaded for a guest of the
 * organization, whom the API refuses them; the stored ones still show.
 */
export function TicketDrillSection({ control, ticket, disabled }: TicketDrillSectionProps) {
  const t = useTranslations("ticket.drill");
  const tCommon = useTranslations("common");
  const form = useFormContext<TicketFormValues>();
  const drillType = useWatch({ control, name: "drillType" });
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const isProcedureTest = drillType === TicketDrillType.PROCEDURE_TEST;
  const isResponseExercise = drillType === TicketDrillType.RESPONSE_EXERCISE;
  const isChaosExperiment = drillType === TicketDrillType.CHAOS_EXPERIMENT;
  const namesPlaybook = isResponseExercise || isChaosExperiment;
  const runbooksOpen = !isRunbooksClosed(me, me?.defaultOrganizationId);

  const runbooksQuery = useQuery({
    queryKey: RUNBOOK_KEYS.list(RUNBOOK_PICKER_PARAMS),
    queryFn: () => listRunbooks(RUNBOOK_PICKER_PARAMS),
    enabled: runbooksOpen && isProcedureTest,
  });

  const drill = ticket?.drill ?? null;
  const playbookPicker = usePlaybookPicker({
    shown: namesPlaybook,
    stored: drill,
    deletedLabel: t("deletedPlaybook"),
  });

  const typeOptions = useMemo(
    (): SelectOption[] =>
      TicketDrillTypeSchema.options.map((type) => ({ value: type, label: t(`types.${type}`) })),
    [t]
  );

  const outcomeOptions = useMemo(
    (): SelectOption[] =>
      TicketDrillOutcomeSchema.options.map((outcome) => ({
        value: outcome,
        label: t(`outcomes.${outcome}`),
      })),
    [t]
  );

  const runbookOptions = useMemo((): SelectOption[] => {
    const byId = new Map<string, SelectOption>();
    if (drill?.runbookId) {
      byId.set(drill.runbookId, {
        value: drill.runbookId,
        label:
          linkLabel({ key: drill.runbookKey, title: drill.runbookTitle }) || t("deletedRunbook"),
      });
    }
    for (const runbook of runbooksQuery.data?.data ?? []) {
      byId.set(runbook.id, { value: runbook.id, label: `${runbook.key} · ${runbook.title}` });
    }
    return [...byId.values()];
  }, [drill, runbooksQuery.data, t]);

  function clearFieldsOfOtherTypes(value: string) {
    const parsed = TicketDrillTypeSchema.safeParse(value);
    const cleared = drillFieldsClearedByType(parsed.success ? parsed.data : undefined);
    for (const [name, fieldValue] of Object.entries(cleared) as [
      keyof typeof cleared,
      string | undefined,
    ][]) {
      form.setValue(name, fieldValue, { shouldDirty: true });
      form.clearErrors(name);
    }
  }

  return (
    <PanelSection title={t("section")}>
      <SelectField
        name="drillType"
        label={t("type")}
        control={control}
        options={typeOptions}
        placeholder={t("typePlaceholder")}
        orientation="horizontal"
        triggerClassName={PANEL_CONTROL_CLASS}
        required
        disabled={disabled}
        onValueChange={clearFieldsOfOtherTypes}
      />
      {isProcedureTest && (
        <SharedSelectField
          name="drillRunbookId"
          label={t("runbook")}
          control={control}
          options={runbookOptions}
          placeholder={t("runbookPlaceholder")}
          searchPlaceholder={tCommon("search")}
          isLoading={runbooksOpen && runbooksQuery.isPending}
          orientation="horizontal"
          className={PANEL_CONTROL_CLASS}
          contentClassName="w-80 min-w-64 max-w-[calc(100vw-2rem)]"
          required
          disabled={disabled}
        />
      )}
      {namesPlaybook && (
        <SharedSelectField
          name="drillPlaybookId"
          label={isResponseExercise ? t("playbook") : t("responseUnderTest")}
          control={control}
          options={playbookPicker.options}
          placeholder={
            isResponseExercise ? t("playbookPlaceholder") : t("responseUnderTestPlaceholder")
          }
          searchPlaceholder={tCommon("search")}
          isLoading={playbookPicker.isLoading}
          orientation="horizontal"
          className={PANEL_CONTROL_CLASS}
          contentClassName="w-80 min-w-64 max-w-[calc(100vw-2rem)]"
          required={isResponseExercise}
          clearable={isChaosExperiment}
          disabled={disabled}
        />
      )}
      <TextField
        name="drillIntervalMonths"
        label={t("interval")}
        control={control}
        type="number"
        min={TICKET_DRILL_INTERVAL_MONTHS_MIN}
        max={TICKET_DRILL_INTERVAL_MONTHS_MAX}
        placeholder={t("intervalPlaceholder")}
        tooltipText={t("intervalHint")}
        orientation="horizontal"
        className={PANEL_CONTROL_CLASS}
        disabled={disabled}
      />
      {ticket && (
        <SharedSelectField
          name="drillOutcome"
          label={t("outcome")}
          control={control}
          options={outcomeOptions}
          placeholder={t("outcomePlaceholder")}
          orientation="horizontal"
          className={PANEL_CONTROL_CLASS}
          clearable
          disabled={disabled}
        />
      )}
      {isChaosExperiment && (
        <div className="col-span-full flex flex-col gap-2">
          {CHAOS_FIELDS.map((field) => (
            <TextareaField
              key={field.name}
              name={field.name}
              label={t(field.stem)}
              control={control}
              placeholder={t(`${field.stem}Placeholder`)}
              maxLength={field.maxLength}
              rows={3}
              required
              disabled={disabled}
            />
          ))}
        </div>
      )}
      {isProcedureTest && runbooksQuery.isError && (
        <p role="alert" className="text-destructive col-span-full text-xs">
          {t("listsLoadError")}
        </p>
      )}
      {playbookPicker.isError && (
        <p role="alert" className="text-destructive col-span-full text-xs">
          {t("playbooksLoadError")}
        </p>
      )}
      {drill &&
        (drill.runbookId || drill.playbookId || drill.previousTicketKey || drill.nextTicketKey) && (
          <div className="col-span-full flex flex-col gap-1.5">
            {drill.runbookId && (
              <LinkRow label={t("runbook")}>
                {drill.runbookKey ? (
                  <Link href={runbookDetailHref(drill.runbookId)} className={LINK_CLASS}>
                    {linkLabel({ key: drill.runbookKey, title: drill.runbookTitle })}
                  </Link>
                ) : (
                  <span className="text-muted-foreground">{t("deletedRunbook")}</span>
                )}
              </LinkRow>
            )}
            {drill.playbookId && (
              <LinkRow label={t("playbook")}>
                {drill.playbookKey ? (
                  <Link href={playbookDetailHref(drill.playbookId)} className={LINK_CLASS}>
                    {linkLabel({ key: drill.playbookKey, title: drill.playbookTitle })}
                  </Link>
                ) : (
                  <span className="text-muted-foreground">{t("deletedPlaybook")}</span>
                )}
              </LinkRow>
            )}
            {drill.previousTicketKey && (
              <LinkRow label={t("previousTicket")}>
                <TicketKeyLink ticketKey={drill.previousTicketKey} className={LINK_CLASS}>
                  {drill.previousTicketKey}
                </TicketKeyLink>
              </LinkRow>
            )}
            {drill.nextTicketKey && (
              <LinkRow label={t("nextTicket")}>
                <TicketKeyLink ticketKey={drill.nextTicketKey} className={LINK_CLASS}>
                  {drill.nextTicketKey}
                </TicketKeyLink>
              </LinkRow>
            )}
          </div>
        )}
    </PanelSection>
  );
}

/**
 * The situation a drill rehearses and when it counts as passed. In the
 * ticket's content below the description, not in the narrow properties panel:
 * both are text that the people and agents running the drill read.
 */
export function TicketDrillBrief({
  control,
  disabled,
}: Pick<TicketDrillSectionProps, "control" | "disabled">) {
  const t = useTranslations("ticket.drill");
  return (
    <div className="flex flex-col gap-4">
      <TextareaField
        name="drillScenario"
        label={t("scenario")}
        control={control}
        placeholder={t("scenarioPlaceholder")}
        maxLength={TICKET_DRILL_SCENARIO_MAX_LENGTH}
        rows={4}
        disabled={disabled}
      />
      <TextareaField
        name="drillSuccessCriteria"
        label={t("successCriteria")}
        control={control}
        placeholder={t("successCriteriaPlaceholder")}
        maxLength={TICKET_DRILL_SUCCESS_CRITERIA_MAX_LENGTH}
        rows={4}
        disabled={disabled}
      />
    </div>
  );
}
