/**
 * Dashboard Layout
 *
 * The Chat shell of every signed-in page. The proxy sends a request without
 * a session to sign-in with a callbackUrl; this gate is the fallback for a
 * session that fails while the page renders.
 *
 * The layout loads the current-user ("me") query on the server and hydrates it
 * around the shell, not in each page: the shell reads the query itself (see
 * AccountSessionSync), and a HydrationBoundary below a component that already
 * observes the query hydrates it only in an effect. Server and client then
 * render the page's first frame from different data. Hydrated above the shell,
 * the query holds the data before anything reads it, on both sides.
 *
 * The shell also gets the session's default organization: the client reads
 * its own session only after mount, and every Chat query key starts with the
 * organization, so without it the first render could not use what the pages
 * prefetched. It hands the server's Chat access answer to the client too,
 * so the queries of every page know on the first render whether Chat is open
 * in the selected organization.
 */

import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { redirect as nextRedirect } from "next/navigation";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { USERS_KEYS } from "@oba/shared/features/users/hooks/use-get-me";
import { auth } from "@oba/shared/libs/auth";
import { AuthError } from "@oba/shared/libs/auth/types";
import { accountOnboardingUrl, appUrl } from "@oba/shared/constants/apps";
import { redirectToAuthApp } from "@oba/shared/libs/i18n/navigation";
import { Locale } from "@oba/shared/types";
import { ChatAppShell } from "@/components/layout/app-shell";
import { getServerChatAccess, loadServerMe } from "@/components/layout/chat-access-server";
import { ChatAccessProvider } from "@/components/layout/use-chat-access";
import { RealtimeProvider } from "@/features/realtime/realtime-provider";
import { VoiceSessionProvider } from "@/features/voice/components/voice-session-provider";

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
    return nextRedirect(accountOnboardingUrl("/", appUrl("chat")));
  }

  // The page shares this request's `/users/me` call (`loadServerMe` is cached
  // per request). A failed load leaves the cache empty; `useGetMe` then
  // fetches on mount and the server answer stays pending.
  const queryClient = makeQueryClient();
  const [me, chatAccess] = await Promise.all([loadServerMe(), getServerChatAccess()]);
  if (me) queryClient.setQueryData(USERS_KEYS.me, me);

  return (
    // `RealtimeProvider` wraps the shell so the menu's unread badges and every
    // page share the tab's one realtime session. The voice call sits above
    // the shell, so it goes on while the user moves between pages.
    <HydrationBoundary state={dehydrate(queryClient)}>
      <ChatAccessProvider serverAccess={chatAccess}>
        <RealtimeProvider>
          <VoiceSessionProvider>
            <ChatAppShell organizationId={session.user.defaultOrganizationId ?? null}>
              {children}
            </ChatAppShell>
          </VoiceSessionProvider>
        </RealtimeProvider>
      </ChatAccessProvider>
    </HydrationBoundary>
  );
}
