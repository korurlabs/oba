import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { ComplianceAccessGate } from "@/features/compliance/components/compliance-access-gate";
import { EvidenceRegister } from "@/features/compliance/components/evidence-register";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("compliance.evidence");
  return { title: t("title"), description: t("subtitle") };
}

/**
 * Evidence Page
 *
 * The organization's evidence register. Server-prefetches the "me" query,
 * which decides whether the write buttons show; the list itself is fetched
 * in the browser under the URL's filters. A guest gets the gate's no-access
 * state instead.
 */
export default async function EvidencePage() {
  const queryClient = makeQueryClient();

  // Best-effort: on a failed prefetch the client fetches through useGetMe.
  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, "compliance-evidence-page");

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <ComplianceAccessGate>
        <EvidenceRegister />
      </ComplianceAccessGate>
    </HydrationBoundary>
  );
}
