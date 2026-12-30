import { useTimeZone, useTranslations } from "next-intl";

import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Badge } from "@oba/ui/sky/badge";
import { LoadError } from "@oba/ui/sky/page-states";
import { describeError } from "@/lib/api/error-text";
import { SkillsApiError } from "@/lib/api/errors";
import { nextTimeOfDayUtc, zoneName } from "@/lib/format-time";
import { useNow } from "@/lib/use-now";

import type { DutyStatus } from "../schemas";

const STATUS_VARIANTS = { ACTIVE: "success", PAUSED: "warning", STOPPED: "secondary" } as const;

/** The titles of refusals that are no failure to load; any other code reads as a failure. */
const ERROR_TITLES: Partial<Record<string, "cannotShow" | "notFound">> = {
  ORG_SEC_003: "cannotShow",
  AGT_SEC_002: "cannotShow",
  SKL_DTY_001: "notFound",
  GEN_API_001: "notFound",
};

const codeOf = (error: unknown) => (error instanceof SkillsApiError ? error.code : null);

export function DutyStatusBadge({ status }: { status: DutyStatus }) {
  const t = useTranslations("duties");
  return <Badge variant={STATUS_VARIANTS[status]}>{t(`status.${status}`)}</Badge>;
}

/**
 * Words a daily start time as "06:30 UTC (09:30 GMT+3)" and the next due moment as "Dec 30,
 * 2026, 09:30 GMT+3", both in the daylight saving that applies at that moment.
 */
export function useDutyTimes(): (startTime: string) => { daily: string; next: string } {
  const t = useTranslations("duties");
  const now = useNow(60_000);
  const timeZone = useTimeZone();
  const { formatDateTime, formatTime } = useDateFormat();
  return (startTime) => {
    const next = nextTimeOfDayUtc(startTime, now);
    const zone = zoneName(next, timeZone);
    return {
      daily: t("daily", { time: startTime, local: formatTime(next), zone }),
      next: `${formatDateTime(next)} ${zone}`,
    };
  };
}

/** Words a refusal in terms of duties; a code without such a text reads as everywhere in Skills. */
export function useDutyErrorText(): (error: unknown) => string {
  const t = useTranslations("duties");
  const tApi = useTranslations("apiErrors");
  return (error) => {
    const key = `errors.${codeOf(error)}`;
    return t.has(key) ? t(key) : describeError(tApi, error);
  };
}

/** Stands in for a page that has nothing to show, and tells a refusal or an unknown duty from a failure. */
export function DutyLoadError({ error, onRetry }: { error: unknown; onRetry: () => void }) {
  const t = useTranslations("duties");
  const tGate = useTranslations("identityGate");
  const errorText = useDutyErrorText();
  return (
    <LoadError
      title={t(ERROR_TITLES[codeOf(error) ?? ""] ?? "loadError")}
      message={errorText(error)}
      onRetry={onRetry}
      retryLabel={tGate("tryAgain")}
    />
  );
}

/** Says that a reload failed, so data kept on screen is not taken for the current answer. */
export function ReloadWarning({ error }: { error: unknown }) {
  const t = useTranslations("duties");
  const reason = useDutyErrorText()(error);
  return (
    <p className="text-warning-text text-sm" role="status">
      {t("reloadFailed", { reason })}
    </p>
  );
}
