"use client";

import type { ReactNode } from "react";
import { useTranslations } from "next-intl";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { EmptyState } from "@oba/ui/sky/page-states";
import { isRunbooksClosed } from "../lib/runbook-access";

interface RunbookAccessGateProps {
  children: ReactNode;
}

/**
 * Shows a no-access state in place of the runbook pages for a guest
 * of the selected organization, whom the server refuses every runbook
 * call. The page's queries live in its children, so for a guest they never
 * mount and no refused request goes out. The dashboard layout hydrates the
 * user, so the answer is known on the first render; while it is not known
 * the page renders and the API decides.
 */
export function RunbookAccessGate({ children }: RunbookAccessGateProps) {
  const t = useTranslations("runbooks.noAccess");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const organizationId = me?.defaultOrganizationId;

  if (!isRunbooksClosed(me, organizationId)) return children;

  const organizationName =
    me?.organizations?.find((organization) => organization.id === organizationId)?.name ?? "";
  return (
    <div className="mx-auto w-full max-w-6xl px-4 py-6 sm:px-6 sm:py-8">
      <EmptyState
        title={t("title")}
        description={t("description", { organization: organizationName })}
      />
    </div>
  );
}
