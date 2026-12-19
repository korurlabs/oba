"use client";

import type { ReactNode } from "react";
import { useTranslations } from "next-intl";
import { Eye, Pencil, Trash2 } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";
import { CARD_SURFACE_CLASS } from "@/lib/card-surface";
import {
  ControlOutcome as ControlOutcomeValue,
  type ControlListResponse,
  type ControlOutcome,
  type ControlStatus,
} from "../schemas";
import { controlHref } from "../lib/compliance-routes";
import { FAIL_CHIP_CLASS } from "./control-outcome-chip";
import { ControlRequirementChips } from "./control-requirement-chips";
import { ControlOutcomeSelect, ControlStatusSelect } from "./control-row-selects";

interface ControlCardProps {
  control: ControlListResponse;
  canManage: boolean;
  /** True while this control's outcome or status is being saved; its selects wait for the answer. */
  isSaving: boolean;
  onEdit: (control: ControlListResponse) => void;
  onDelete: (control: ControlListResponse) => void;
  onOutcomeChange: (control: ControlListResponse, outcome: ControlOutcome) => void;
  onStatusChange: (control: ControlListResponse, status: ControlStatus) => void;
}

/** One labelled value in the card's meta row. */
function ControlField({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex min-w-0 flex-col gap-1.5">
      <span className="kazan-grid-label flex items-center gap-1.5">{label}</span>
      <div className="flex min-h-8 items-center">{children}</div>
    </div>
  );
}

/**
 * A block of control text. The text keeps its own line breaks, so numbered fix
 * steps stay one per line, and long words wrap rather than widen the card.
 */
function ControlText({ label, text }: { label: string; text: string }) {
  return (
    <div className="flex min-w-0 flex-col gap-1.5">
      <span className="kazan-grid-label flex items-center gap-1.5">{label}</span>
      <p className="text-foreground/85 text-sm leading-relaxed break-words whitespace-pre-line">
        {text}
      </p>
    </div>
  );
}

/**
 * One control as a work card, with the surface and blue hover edge of Kazan's
 * ticket card. Everything about the control is readable on the card itself:
 * the text wraps in full and the meta row wraps on a narrow screen. Outcome
 * and status are selects for an organization admin and read-only chips for
 * every other reader, who may not change them. A reader who is not an admin
 * opens the control read-only, to see the policies that cover it. The Annex
 * A requirements it meets sit beside its name, each a link. A click
 * anywhere else on the card leads to the control's page: the name is a link
 * stretched over the card, and the buttons and selects sit above it.
 */
export function ControlCard({
  control,
  canManage,
  isSaving,
  onEdit,
  onDelete,
  onOutcomeChange,
  onStatusChange,
}: ControlCardProps) {
  const t = useTranslations("compliance");
  const dates = useDateFormat();

  return (
    <article
      className={cn(
        CARD_SURFACE_CLASS,
        "relative flex min-w-0 flex-col gap-5 p-5 sm:p-6",
        "transition-[border-color,box-shadow,opacity] duration-150 ease-in-out",
        "hover:border-primary/50"
      )}
    >
      <header className="flex items-start justify-between gap-3">
        <div className="flex min-w-0 flex-1 flex-wrap items-start justify-between gap-x-4 gap-y-2">
          <div className="flex min-w-0 flex-col gap-1">
            <span className="text-muted-foreground font-mono text-xs font-semibold tracking-[0.08em]">
              {control.key}
            </span>
            <h3 className="text-foreground text-base leading-snug font-semibold break-words">
              <Link
                href={controlHref(control.key)}
                className="hover:text-primary underline-offset-2 after:absolute after:inset-0 hover:underline"
              >
                {control.name}
              </Link>
            </h3>
          </div>
          <ControlRequirementChips
            controlId={control.id}
            className="relative z-10 shrink-0 sm:max-w-[45%] sm:justify-end"
          />
        </div>
        {!canManage && (
          <div className="relative z-10 -mt-1 -mr-2 flex shrink-0 items-center gap-1">
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label={`${t("controls.view")}: ${control.name}`}
              title={t("controls.view")}
              onClick={() => onEdit(control)}
            >
              <Eye className="h-4 w-4" />
            </Button>
          </div>
        )}
        {canManage && (
          <div className="relative z-10 -mt-1 -mr-2 flex shrink-0 items-center gap-1">
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label={`${t("controls.edit")}: ${control.name}`}
              title={t("controls.edit")}
              onClick={() => onEdit(control)}
            >
              <Pencil className="h-4 w-4" />
            </Button>
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label={`${t("controls.delete")}: ${control.name}`}
              title={t("controls.delete")}
              className="text-destructive hover:text-destructive hover:[&_svg]:text-destructive"
              onClick={() => onDelete(control)}
            >
              <Trash2 className="h-4 w-4" />
            </Button>
          </div>
        )}
      </header>

      <div className="relative z-10 flex flex-wrap items-start gap-x-8 gap-y-4">
        <ControlField label={t("controls.columns.weight")}>
          <span className="kazan-grid-number h-6 w-auto min-w-6 px-1.5">{control.weight}</span>
        </ControlField>
        <ControlField label={t("controls.columns.outcome")}>
          {canManage ? (
            <ControlOutcomeSelect
              value={control.outcome}
              controlName={control.name}
              disabled={isSaving}
              onChange={(outcome) => onOutcomeChange(control, outcome)}
            />
          ) : (
            <span
              className={cn(
                "kazan-grid-chip",
                control.outcome === ControlOutcomeValue.FAIL && FAIL_CHIP_CLASS
              )}
            >
              {t(`outcomes.${control.outcome}`)}
            </span>
          )}
        </ControlField>
        <ControlField label={t("controls.columns.status")}>
          {canManage ? (
            <ControlStatusSelect
              value={control.status}
              controlName={control.name}
              disabled={isSaving}
              onChange={(status) => onStatusChange(control, status)}
            />
          ) : (
            <span className="kazan-grid-chip">{t(`statuses.${control.status}`)}</span>
          )}
        </ControlField>
        <ControlField label={t("controls.columns.updatedAt")}>
          <span className="text-muted-foreground font-mono text-xs whitespace-nowrap tabular-nums">
            {dates.formatDate(control.updatedAt)}
          </span>
        </ControlField>
      </div>

      <div className="kazan-grid-divider flex flex-col gap-5 pt-5">
        {control.description && (
          <ControlText label={t("controls.fields.description")} text={control.description} />
        )}
        <ControlText label={t("controls.fields.expected")} text={control.expected} />
      </div>
    </article>
  );
}

/** A placeholder card in the shape of a control card while the list loads. */
export function ControlCardSkeleton() {
  return (
    <div className="border-border bg-card dark:bg-muted animate-pulse rounded-none border p-5 sm:p-6">
      <div className="bg-muted mb-5 h-5 w-2/3" />
      <div className="mb-5 flex flex-wrap gap-8">
        <div className="bg-muted h-12 w-16" />
        <div className="bg-muted h-12 w-36" />
        <div className="bg-muted h-12 w-36" />
      </div>
      <div className="space-y-2">
        <div className="bg-muted h-4 w-full" />
        <div className="bg-muted h-4 w-5/6" />
        <div className="bg-muted h-4 w-3/4" />
      </div>
    </div>
  );
}
