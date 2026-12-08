import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { isKazanClosedOnServer } from "@/components/layout/kazan-access-server";
import {
  getComplianceScore,
  getComplianceScoreTrend,
  listFrameworks,
} from "@/features/compliance/api";
import { COMPLIANCE_SCORE_KEYS, FRAMEWORK_KEYS } from "@/features/compliance/hooks/query-keys";
import { COMPLIANCE_SCORE_TREND_DAYS, ISO27001_FRAMEWORK_KEY } from "@/features/compliance/schemas";
import { ComplianceAccessGate } from "@/features/compliance/components/compliance-access-gate";
import { ComplianceScoreOverview } from "@/features/compliance/components/compliance-score-overview";
import { isComplianceClosedOnServer } from "@/features/compliance/lib/compliance-access-server";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("compliance");
  return { title: t("title"), description: t("description") };
}

/**
 * Compliance score overview: one rating of the organization's security posture,
 * computed from its own controls, with its breakdown by category and its trend,
 * and the ISO 27001 readiness under it. Server-prefetches the score, the
 * trend and the framework under the keys the client hooks
 * read, so the page renders with data in the first HTML payload. The
 * dashboard layout already gates auth; a guest of the organization, whom the
 * API refuses the compliance score, gets the gate's no-access state instead.
 */
export default async function ComplianceScorePage() {
  const queryClient = makeQueryClient();

  // Best-effort: on a failure the client fetches through useComplianceScore and
  // useComplianceScoreTrend. Skipped without Kazan in the organization: the API
  // would refuse it, and the no-access panel takes the place of the page.
  // Skipped for a guest as well, for the same reason.
  if (!(await isKazanClosedOnServer()) && !(await isComplianceClosedOnServer())) {
    const [score, trend, framework] = await Promise.allSettled([
      getComplianceScore(),
      getComplianceScoreTrend(COMPLIANCE_SCORE_TREND_DAYS),
      listFrameworks({ key: ISO27001_FRAMEWORK_KEY }),
    ]);
    if (framework.status === "fulfilled") {
      queryClient.setQueryData(FRAMEWORK_KEYS.byKey(ISO27001_FRAMEWORK_KEY), framework.value);
    } else {
      logPrefetchFailure("framework", framework.reason);
    }
    if (score.status === "fulfilled") {
      queryClient.setQueryData(COMPLIANCE_SCORE_KEYS.current(), score.value);
    } else {
      logPrefetchFailure("score", score.reason);
    }
    if (trend.status === "fulfilled") {
      queryClient.setQueryData(
        COMPLIANCE_SCORE_KEYS.trend(COMPLIANCE_SCORE_TREND_DAYS),
        trend.value
      );
    } else {
      logPrefetchFailure("trend", trend.reason);
    }
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <ComplianceAccessGate>
        <ComplianceScoreOverview />
      </ComplianceAccessGate>
    </HydrationBoundary>
  );
}

function logPrefetchFailure(query: string, error: unknown) {
  const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
  console.error(`[compliance-page] ${query} prefetch failed, client will refetch:`, message);
}
