"use client";

import type { ReactNode } from "react";
import { ShieldOff } from "lucide-react";
import { useTranslations } from "next-intl";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { EmptyState } from "@/components/ui/empty-state";
import { isDisasterDrillsClosed } from "../lib/disaster-drill-access";

interface DisasterDrillAccessGateProps {
  children: ReactNode;
}

/**
 * Shows a no-access state in place of the Disaster Drills register for a
 * guest of the selected organization. The register's queries live in its
 * children, so for a guest they never mount. The dashboard layout hydrates
 * the user, so the answer is known on the first render.
 */
export function DisasterDrillAccessGate({ children }: DisasterDrillAccessGateProps) {
  const t = useTranslations("disasterDrills.noAccess");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const organizationId = me?.defaultOrganizationId;

  if (!isDisasterDrillsClosed(me, organizationId)) return children;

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
