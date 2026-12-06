import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { isKazanClosedOnServer } from "@/components/layout/kazan-access-server";
import { listControls } from "@/features/compliance/api";
import { CONTROL_KEYS } from "@/features/compliance/hooks/query-keys";
import { ControlStatusSchema } from "@/features/compliance/schemas";
import { ControlList } from "@/features/compliance/components/control-list";
import { ComplianceAccessGate } from "@/features/compliance/components/compliance-access-gate";
import { isComplianceClosedOnServer } from "@/features/compliance/lib/compliance-access-server";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("compliance");
  return {
    title: t("controls.title"),
    description: t("controls.description"),
  };
}

interface ControlsPageProps {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}

/**
 * Controls Page
 *
 * The organization's compliance controls. Server-prefetches the "me" query,
 * which decides whether the write buttons show, and the control list under
 * the status filter in the URL, so the table renders with data in the first
 * HTML payload. An unknown status lists every control, as the client's filter
 * parser reads it. The dashboard layout already gates auth; a guest of the
 * organization, whom the API refuses the compliance score, gets the gate's
 * no-access state instead.
 */
export default async function ControlsPage({ searchParams }: ControlsPageProps) {
  const queryClient = makeQueryClient();

  // Best-effort: on a failed prefetch the client fetches through useGetMe.
  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, "compliance-controls-page");

  // Best-effort as well: on a failure the client fetches through useControls.
  // Skipped without Kazan in the organization: the API would refuse it, and
  // the no-access panel takes the place of the page. Skipped for a guest as
  // well, for the same reason.
  if (!(await isKazanClosedOnServer()) && !(await isComplianceClosedOnServer())) {
    const parsed = ControlStatusSchema.safeParse((await searchParams).status);
    const status = parsed.success ? parsed.data : undefined;
    try {
      queryClient.setQueryData(
        CONTROL_KEYS.list(status),
        await listControls(status ? { status } : undefined)
      );
    } catch (error) {
      const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
      console.error("[compliance-controls-page] prefetch failed, client will refetch:", message);
    }
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <ComplianceAccessGate>
        <ControlList />
      </ComplianceAccessGate>
    </HydrationBoundary>
  );
}
