"use client";

import type { ReactNode } from "react";
import { useTranslations } from "next-intl";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { EmptyState } from "@oba/ui/sky/page-states";
import { isDrillsClosed } from "../lib/drill-access";

interface DrillAccessGateProps {
  children: ReactNode;
}

/**
 * Shows a no-access state in place of the Drills register for a
 * guest of the selected organization. The register's queries live in its
 * children, so for a guest they never mount. The dashboard layout hydrates
 * the user, so the answer is known on the first render.
 */
export function DrillAccessGate({ children }: DrillAccessGateProps) {
  const t = useTranslations("drills.noAccess");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const organizationId = me?.defaultOrganizationId;

  if (!isDrillsClosed(me, organizationId)) return children;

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
