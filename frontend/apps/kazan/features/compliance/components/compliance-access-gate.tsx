"use client";

import type { ReactNode } from "react";
import { useTranslations } from "next-intl";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { EmptyState } from "@oba/ui/sky/page-states";
import { isComplianceClosed } from "../lib/compliance-access";

interface ComplianceAccessGateProps {
  children: ReactNode;
}

/**
 * Shows a no-access state in place of a compliance page for a guest of the
 * selected organization, whom the server refuses every compliance score read. The
 * page's queries live in its children, so for a guest they never mount and
 * no refused request goes out. The dashboard layout hydrates the user, so the
 * answer is known on the first render; while it is not known the page
 * renders and the API decides.
 */
export function ComplianceAccessGate({ children }: ComplianceAccessGateProps) {
  const t = useTranslations("compliance.noAccess");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const organizationId = me?.defaultOrganizationId;

  if (!isComplianceClosed(me, organizationId)) return children;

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
