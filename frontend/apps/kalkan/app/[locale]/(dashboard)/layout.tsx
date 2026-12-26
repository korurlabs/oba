/**
 * Dashboard Layout
 *
 * The Kalkan shell of every signed-in page. The home page at `/` sits
 * outside it: it is the sign-in gateway, which shows the "Signing in failed"
 * screen to a visitor whose sign-in failed and otherwise routes the user on to
 * the first space, or to the Recent page (see `app/[locale]/page.tsx`). That
 * screen must reach a visitor without a session, which this layout would send
 * straight to sign-in. The proxy sends a request without
 * a session to sign-in with a callbackUrl; this gate is the fallback for a
 * session that fails while the page renders.
 *
 * The layout server-prefetches the current-user ("me") query and the page
 * tree and hydrates them around the shell, not in each page: the shell reads
 * both itself (AccountSessionSync, the sidebar's page trees), and a
 * HydrationBoundary below a component that already observes a query hydrates
 * it only in an effect. Server and client then
 * render the page's first frame from different data. Hydrated above the shell,
 * the query holds the data before anything reads it, on both sides.
 *
 * The shell also gets the session's default organization: the client reads
 * its own session only after mount, and every Kalkan query key starts with the
 * organization, so without it the first render could not use what the pages
 * prefetched.
 */

import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { cookies } from "next/headers";
import { redirect as nextRedirect } from "next/navigation";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { auth } from "@oba/shared/libs/auth";
import { AuthError } from "@oba/shared/libs/auth/types";
import { accountOnboardingUrl, appUrl } from "@oba/shared/constants/apps";
import { redirectToAuthApp } from "@oba/shared/libs/i18n/navigation";
import { Locale } from "@oba/shared/types";
import { readSkyMenuState } from "@oba/ui/sky/menu-state";
import { KalkanAppShell } from "@/components/layout/kalkan-app-shell";
import { prefetchPageTree } from "@/features/pages/lib/prefetch";

export const dynamic = "force-dynamic";

export default async function DashboardLayout({
  children,
  params,
}: {
  children: React.ReactNode;
  params: Promise<{ locale: string }>;
}) {
  const locale = (await params).locale as Locale;
  const session = await auth();

  if (!session?.user || session.error === AuthError.REFRESH_TOKEN_ERROR) {
    return redirectToAuthApp(locale, "login");
  }

  // Pending users onboard in the account app, which returns them to the gateway.
  if (session.userStatus === "PENDING_ONBOARDING") {
    return nextRedirect(accountOnboardingUrl("/", appUrl("kalkan")));
  }

  const queryClient = makeQueryClient();
  // Best-effort: on a failed prefetch the client fetches through useGetMe.
  await prefetchMe(queryClient, session.accessToken, "dashboard-layout");
  const organizationId = session.user.defaultOrganizationId ?? null;
  if (organizationId) {
    await prefetchPageTree(queryClient, organizationId, "dashboard-layout");
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <KalkanAppShell
        organizationId={organizationId}
        menuState={readSkyMenuState(await cookies())}
      >
        {children}
      </KalkanAppShell>
    </HydrationBoundary>
  );
}
