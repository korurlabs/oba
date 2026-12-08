"use client";

import { useMemo, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { useQuery } from "@tanstack/react-query";
import type { Control } from "react-hook-form";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import {
  SelectField as SharedSelectField,
  type SelectOption,
} from "@oba/shared/features/form/components";
import { SelectField, TextField } from "@/components/ui/form-fields";
import { listControls } from "@/features/compliance/api";
import { CONTROL_KEYS } from "@/features/compliance/hooks/query-keys";
import { useRisks } from "@/features/compliance/hooks/use-risks";
import { isComplianceClosed } from "@/features/compliance/lib/compliance-access";
import { controlKeyHref, riskDetailHref } from "@/features/compliance/lib/compliance-routes";
import { RiskSortBy, SortDirection } from "@/features/compliance/schemas";
import { listPlaybooks } from "@/features/playbooks/api";
import { PLAYBOOK_KEYS } from "@/features/playbooks/hooks/query-keys";
import { isPlaybooksClosed } from "@/features/playbooks/lib/playbook-access";
import { playbookDetailHref } from "@/features/playbooks/lib/playbook-routes";
import { PlaybookSortBy, type PlaybookListParams } from "@/features/playbooks/schemas";
import {
  TICKET_DRILL_INTERVAL_MONTHS_MAX,
  TICKET_DRILL_INTERVAL_MONTHS_MIN,
  TicketDrillTypeSchema,
  type TicketComplianceLinkResponse,
  type TicketDetailResponse,
  type TicketFormValues,
} from "../schemas";
import { PANEL_CONTROL_CLASS, PanelSection } from "./ticket-panel-section";
import { TicketKeyLink } from "./ticket-key-link";

/** Every playbook, by key: the picker searches them in the browser. */
const PLAYBOOK_PICKER_PARAMS: PlaybookListParams = {
  sortBy: PlaybookSortBy.key,
  sortDirection: "asc",
};

const LINK_CLASS = "text-primary text-xs font-medium hover:underline";

interface TicketDrillSectionProps {
  control: Control<TicketFormValues>;
  /** The saved ticket in edit mode; its stored links are listed and stay selectable. */
  ticket: TicketDetailResponse | null;
  disabled: boolean;
}

function linkLabel(item: { key?: string | null; title?: string | null }): string {
  return [item.key, item.title].filter(Boolean).join(" · ");
}

/**
 * Options from the organization's list, with the ticket's stored links in
 * front, so a link the list no longer offers (or has not loaded yet) still
 * shows by name instead of a blank chip.
 */
function mergeOptions(
  stored: readonly TicketComplianceLinkResponse[] | null | undefined,
  listed: readonly { id: string; key: string; label: string }[]
): SelectOption[] {
  const byId = new Map<string, SelectOption>();
  for (const item of stored ?? []) {
    byId.set(item.id, { value: item.id, label: linkLabel(item) });
  }
  for (const item of listed) {
    byId.set(item.id, { value: item.id, label: `${item.key} · ${item.label}` });
  }
  return [...byId.values()];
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
 * DRILL: the drill type, the playbook the drill follows, the interval to the
 * next drill ticket, and the risks and controls the drill proves. For a saved
 * drill it also links the stored playbook, risks and controls, and the
 * previous and next tickets of the series.
 *
 * The playbook, risk and control lists are not loaded for a guest of the
 * organization, whom the API refuses them; the stored links still show.
 */
export function TicketDrillSection({ control, ticket, disabled }: TicketDrillSectionProps) {
  const t = useTranslations("ticket.drill");
  const tCommon = useTranslations("common");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const playbooksOpen = !isPlaybooksClosed(me, me?.defaultOrganizationId);
  const complianceOpen = !isComplianceClosed(me, me?.defaultOrganizationId);

  const playbooksQuery = useQuery({
    queryKey: PLAYBOOK_KEYS.list(PLAYBOOK_PICKER_PARAMS),
    queryFn: () => listPlaybooks(PLAYBOOK_PICKER_PARAMS),
    enabled: playbooksOpen,
  });
  const risksQuery = useRisks(
    { sortBy: RiskSortBy.key, sortDirection: SortDirection.asc },
    { enabled: complianceOpen }
  );
  // The same key and request as `useControls()`, so the two share one cache entry.
  const controlsQuery = useQuery({
    queryKey: CONTROL_KEYS.list(),
    queryFn: () => listControls(),
    enabled: complianceOpen,
  });

  const drill = ticket?.drill ?? null;

  const typeOptions = useMemo(
    (): SelectOption[] =>
      TicketDrillTypeSchema.options.map((type) => ({ value: type, label: t(`types.${type}`) })),
    [t]
  );

  const playbookOptions = useMemo((): SelectOption[] => {
    const byId = new Map<string, SelectOption>();
    if (drill?.playbookId) {
      byId.set(drill.playbookId, {
        value: drill.playbookId,
        label:
          linkLabel({ key: drill.playbookKey, title: drill.playbookTitle }) || t("deletedPlaybook"),
      });
    }
    for (const playbook of playbooksQuery.data?.data ?? []) {
      byId.set(playbook.id, { value: playbook.id, label: `${playbook.key} · ${playbook.title}` });
    }
    return [...byId.values()];
  }, [drill, playbooksQuery.data, t]);

  const riskOptions = useMemo(
    () =>
      mergeOptions(
        ticket?.risks,
        (risksQuery.data?.data ?? []).map((risk) => ({
          id: risk.id,
          key: risk.key,
          label: risk.title,
        }))
      ),
    [ticket?.risks, risksQuery.data]
  );

  const controlOptions = useMemo(
    () =>
      mergeOptions(
        ticket?.controls,
        (controlsQuery.data?.data ?? []).map((item) => ({
          id: item.id,
          key: item.key,
          label: item.name,
        }))
      ),
    [ticket?.controls, controlsQuery.data]
  );

  const risks = ticket?.risks ?? [];
  const controls = ticket?.controls ?? [];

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
      />
      <SharedSelectField
        name="drillPlaybookId"
        label={t("playbook")}
        control={control}
        options={playbookOptions}
        placeholder={t("playbookPlaceholder")}
        searchPlaceholder={tCommon("search")}
        isLoading={playbooksOpen && playbooksQuery.isPending}
        orientation="horizontal"
        className={PANEL_CONTROL_CLASS}
        contentClassName="w-80 min-w-64 max-w-[calc(100vw-2rem)]"
        required
        disabled={disabled}
      />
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
      <SharedSelectField
        isMulti
        name="drillRiskIds"
        label={t("risks")}
        control={control}
        options={riskOptions}
        placeholder={t("risksPlaceholder")}
        searchPlaceholder={tCommon("search")}
        isLoading={complianceOpen && risksQuery.isPending}
        orientation="horizontal"
        className={PANEL_CONTROL_CLASS}
        contentClassName="w-80 min-w-64 max-w-[calc(100vw-2rem)]"
        disabled={disabled}
      />
      <SharedSelectField
        isMulti
        name="drillControlIds"
        label={t("controls")}
        control={control}
        options={controlOptions}
        placeholder={t("controlsPlaceholder")}
        searchPlaceholder={tCommon("search")}
        isLoading={complianceOpen && controlsQuery.isPending}
        orientation="horizontal"
        className={PANEL_CONTROL_CLASS}
        contentClassName="w-80 min-w-64 max-w-[calc(100vw-2rem)]"
        disabled={disabled}
      />
      {(playbooksQuery.isError || risksQuery.isError || controlsQuery.isError) && (
        <p role="alert" className="text-destructive col-span-full text-xs">
          {t("listsLoadError")}
        </p>
      )}
      {drill && (
        <div className="col-span-full flex flex-col gap-1.5">
          <LinkRow label={t("playbook")}>
            {drill.playbookKey ? (
              <Link href={playbookDetailHref(drill.playbookId)} className={LINK_CLASS}>
                {linkLabel({ key: drill.playbookKey, title: drill.playbookTitle })}
              </Link>
            ) : (
              <span className="text-muted-foreground">{t("deletedPlaybook")}</span>
            )}
          </LinkRow>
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
          {risks.length > 0 && (
            <LinkRow label={t("risks")}>
              {risks.map((risk) => (
                <Link
                  key={risk.id}
                  href={riskDetailHref(risk.id)}
                  className={LINK_CLASS}
                  title={risk.title}
                >
                  {risk.key}
                </Link>
              ))}
            </LinkRow>
          )}
          {controls.length > 0 && (
            <LinkRow label={t("controls")}>
              {controls.map((item) => (
                <Link
                  key={item.id}
                  href={controlKeyHref(item.key)}
                  className={LINK_CLASS}
                  title={item.title}
                >
                  {item.key}
                </Link>
              ))}
            </LinkRow>
          )}
        </div>
      )}
    </PanelSection>
  );
}
