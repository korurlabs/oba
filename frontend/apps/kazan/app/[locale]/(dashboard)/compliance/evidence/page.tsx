import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { isKazanClosedOnServer } from "@/components/layout/kazan-access-server";
import { listEvidence } from "@/features/compliance/api";
import { EVIDENCE_KEYS } from "@/features/compliance/hooks/query-keys";
import {
  loadEvidenceFilterParams,
  toEvidenceListParams,
} from "@/features/compliance/hooks/register-filter-params";
import { ComplianceAccessGate } from "@/features/compliance/components/compliance-access-gate";
import { EvidenceRegister } from "@/features/compliance/components/evidence-register";
import { isComplianceClosedOnServer } from "@/features/compliance/lib/compliance-access-server";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("compliance.evidence");
  return { title: t("title"), description: t("subtitle") };
}

interface EvidencePageProps {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}

/**
 * Evidence Page
 *
 * The organization's evidence register. Server-prefetches the "me" query,
 * which decides whether the write buttons show, and the evidence list under
 * the URL's filters, parsed with the client's own parsers, so the table
 * renders with data in the first HTML payload. A guest gets the gate's
 * no-access state instead.
 */
export default async function EvidencePage({ searchParams }: EvidencePageProps) {
  const queryClient = makeQueryClient();

  // Best-effort: on a failed prefetch the client fetches through useGetMe.
  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, "compliance-evidence-page");

  // Best-effort as well: on a failure the client fetches through
  // useEvidenceList. Skipped without Kazan in the organization or for a
  // guest: the API would refuse it, and the no-access panel takes the place
  // of the page.
  if (!(await isKazanClosedOnServer()) && !(await isComplianceClosedOnServer())) {
    const params = toEvidenceListParams(loadEvidenceFilterParams(await searchParams));
    try {
      queryClient.setQueryData(EVIDENCE_KEYS.list(params), await listEvidence(params));
    } catch (error) {
      const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
      console.error("[compliance-evidence-page] prefetch failed, client will refetch:", message);
    }
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <ComplianceAccessGate>
        <EvidenceRegister />
      </ComplianceAccessGate>
    </HydrationBoundary>
  );
}
