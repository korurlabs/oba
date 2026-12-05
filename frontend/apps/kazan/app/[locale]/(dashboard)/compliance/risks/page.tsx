import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { ComplianceAccessGate } from "@/features/compliance/components/compliance-access-gate";
import { RiskRegister } from "@/features/compliance/components/risk-register";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("compliance.risks");
  return { title: t("title"), description: t("subtitle") };
}

/**
 * Risks Page
 *
 * The organization's risk register with its heat map. Server-prefetches the
 * "me" query, which decides whether the write buttons show; the list itself
 * is fetched in the browser under the URL's filters. A guest gets the gate's
 * no-access state instead.
 */
export default async function RisksPage() {
  const queryClient = makeQueryClient();

  // Best-effort: on a failed prefetch the client fetches through useGetMe.
  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, "compliance-risks-page");

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <ComplianceAccessGate>
        <RiskRegister />
      </ComplianceAccessGate>
    </HydrationBoundary>
  );
}
