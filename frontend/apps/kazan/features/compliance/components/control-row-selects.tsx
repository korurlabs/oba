"use client";

import { useTranslations } from "next-intl";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import {
  CONTROL_OUTCOMES,
  CONTROL_STATUSES,
  ControlOutcomeSchema,
  ControlStatusSchema,
  type ControlOutcome,
  type ControlStatus,
} from "../schemas";

interface RowSelectProps<T> {
  value: T;
  /** Names the row for screen readers, since every row has the same select. */
  controlName: string;
  disabled?: boolean;
  onChange: (value: T) => void;
}

/** The outcome of one control in the list; a change saves it and moves the score. */
export function ControlOutcomeSelect({
  value,
  controlName,
  disabled,
  onChange,
}: RowSelectProps<ControlOutcome>) {
  const t = useTranslations("compliance");

  const handleChange = (next: string) => {
    const parsed = ControlOutcomeSchema.safeParse(next);
    if (parsed.success && parsed.data !== value) onChange(parsed.data);
  };

  return (
    <Select value={value} onValueChange={handleChange} disabled={disabled}>
      <SelectTrigger
        size="sm"
        className="w-36"
        aria-label={`${t("controls.columns.outcome")}: ${controlName}`}
      >
        <SelectValue />
      </SelectTrigger>
      <SelectContent>
        {CONTROL_OUTCOMES.map((outcome) => (
          <SelectItem key={outcome} value={outcome}>
            {t(`outcomes.${outcome}`)}
          </SelectItem>
        ))}
      </SelectContent>
    </Select>
  );
}

/** The workflow status of one control in the list; it never moves the score. */
export function ControlStatusSelect({
  value,
  controlName,
  disabled,
  onChange,
}: RowSelectProps<ControlStatus>) {
  const t = useTranslations("compliance");

  const handleChange = (next: string) => {
    const parsed = ControlStatusSchema.safeParse(next);
    if (parsed.success && parsed.data !== value) onChange(parsed.data);
  };

  return (
    <Select value={value} onValueChange={handleChange} disabled={disabled}>
      <SelectTrigger
        size="sm"
        className="w-36"
        aria-label={`${t("controls.columns.status")}: ${controlName}`}
      >
        <SelectValue />
      </SelectTrigger>
      <SelectContent>
        {CONTROL_STATUSES.map((status) => (
          <SelectItem key={status} value={status}>
            {t(`statuses.${status}`)}
          </SelectItem>
        ))}
      </SelectContent>
    </Select>
  );
}
