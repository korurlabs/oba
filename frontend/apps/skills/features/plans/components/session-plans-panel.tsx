"use client";

import Link from "next/link";
import { useTranslations } from "next-intl";

import { Badge } from "@oba/ui/sky/badge";
import { describeError } from "@/lib/api/error-text";
import { dateTimeText } from "@/lib/format-time";

import { PLANS_PAGE_SIZE, usePlans } from "../hooks/use-plans";
import type { PlanListResponse } from "../schemas";
import { PlanReviewBadge } from "./plan-review-badge";

/** The plans a session wrote a version of, newest change first, each linking to its plan page. */
export function SessionPlansPanel({ sessionId }: { sessionId: string }) {
  const t = useTranslations("plans");
  const tApi = useTranslations("apiErrors");
  const tTime = useTranslations("time");
  const plans = usePlans({ sessionId, page: 1, amount: PLANS_PAGE_SIZE });
  const rows = plans.data?.data;
  if (plans.error !== null && rows == null) {
    return (
      <p className="text-error text-sm" role="alert">
        {t("sessionPanel.loadFailed", { reason: describeError(tApi, plans.error) })}
      </p>
    );
  }
  if (rows == null) {
    return <p className="text-muted-foreground text-sm">{t("list.loading")}</p>;
  }
  if (rows.length === 0) {
    return <p className="text-muted-foreground text-sm">{t("sessionPanel.empty")}</p>;
  }
  return (
    <ul className="flex flex-col divide-y rounded-md border">
      {rows.map((plan: PlanListResponse) => {
        return (
          <li key={plan.id} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-3 py-2">
            <div className="flex min-w-0 flex-1 flex-col">
              <Link
                href={`/plans/${encodeURIComponent(plan.id)}`}
                className="font-medium break-words hover:underline"
              >
                {plan.title}
              </Link>
              {plan.path && (
                <span className="text-muted-foreground font-mono text-xs break-all">
                  {plan.path}
                </span>
              )}
            </div>
            <Badge variant="secondary">{t(`kind.${plan.kind}`)}</Badge>
            <PlanReviewBadge state={plan.reviewState} />
            <span className="text-muted-foreground text-xs tabular-nums">
              {/* An agent plan's feedback never waits for a session. */}
              {plan.openFeedbackCount > 0 && plan.kind !== "AGENT"
                ? t("sessionPanel.versionsWithFeedback", {
                    count: plan.latestVersionNumber,
                    feedback: plan.openFeedbackCount,
                  })
                : t("sessionPanel.versions", { count: plan.latestVersionNumber })}
            </span>
            <span className="text-muted-foreground text-xs">
              {dateTimeText(tTime, plan.lastChangedAt)}
            </span>
          </li>
        );
      })}
    </ul>
  );
}
