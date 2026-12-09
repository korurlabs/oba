"use client";

import type { ReactNode } from "react";
import { ShieldOff } from "lucide-react";
import { useTranslations } from "next-intl";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { EmptyState } from "@/components/ui/empty-state";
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
    <EmptyState
      Icon={ShieldOff}
      title={t("title")}
      description={t("description", { organization: organizationName })}
    />
  );
}
