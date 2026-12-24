"use client";

import {
  createContext,
  Fragment,
  useContext,
  useEffect,
  useLayoutEffect,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { useQueryClient } from "@tanstack/react-query";
import { getSession, useSession } from "next-auth/react";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { setPageUser, USER_CHANGED } from "@/lib/api/page-user";
import { mailOwner } from "../lib/mail-owner";

const PageUserContext = createContext<string | null>(null);

/**
 * Knows whose page this is, and starts it afresh when another person signs in,
 * which can happen in a second window. `renderedFor` is the user the server
 * rendered with. A session that is loading or lost says nothing about the
 * person at the screen, so the last known user stays.
 */
export function PageUserProvider({
  renderedFor,
  children,
}: {
  renderedFor: string | null;
  children: ReactNode;
}) {
  const t = useTranslations("problems.userChanged");
  const { data: session } = useSession();
  const queryClient = useQueryClient();
  const [userId, setUserId] = useState(renderedFor);
  if (session?.sub && session.sub !== userId) setUserId(session.sub);

  // Before the effects in which the page's queries send their first request.
  useLayoutEffect(() => setPageUser(userId), [userId]);

  // The account menu saves without Mail's client, so its refusal is noticed here.
  useEffect(
    () =>
      queryClient.getMutationCache().subscribe((event) => {
        if (event.type !== "updated" || event.action.type !== "error") return;
        const refusal = event.action.error.cause as { code?: unknown } | undefined;
        if (refusal?.code === USER_CHANGED) void getSession();
      }),
    [queryClient]
  );

  const previous = useRef(userId);
  useEffect(() => {
    if (previous.current === userId) return;
    previous.current = userId;
    // The new key below has unmounted the old page, so what only it used is inactive by now.
    queryClient.removeQueries({ type: "inactive" });
    void queryClient.resetQueries({ type: "active" });
    toast.dismiss();
    toast.info(t("title"));
  }, [userId, queryClient, t]);

  return (
    <PageUserContext value={userId}>
      <Fragment key={userId}>{children}</Fragment>
    </PageUserContext>
  );
}

export function usePageUser(): string | null {
  return useContext(PageUserContext);
}

/** Whose mail the page shows; null while there is no organization, so queries keyed on it wait. */
export function useMailOwner(): string | null {
  return mailOwner(usePageUser(), useOrganizationId());
}
