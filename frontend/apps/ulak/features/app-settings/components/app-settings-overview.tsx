"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import { GRANTED_APP_OF, isAppDeployed } from "@oba/shared/constants/apps";
import { useRuntimeConfig } from "@oba/shared/providers/RuntimeConfigProvider";
import { TableLoading } from "@oba/ui/sky/page-states";
import { useAppGrants } from "@/features/organizations/hooks/use-app-access";
import { OrganizationLoadError } from "@/features/organizations/components/organization-load-error";
import { GRANTABLE_APP_IDS } from "../lib/app-catalog";
import { AppSettingsCard } from "./app-settings-card";

interface AppSettingsOverviewProps {
  organizationId: string;
}

/**
 * The organization's apps and their settings in one place: one card per
 * grantable app this deployment serves, in catalogue order, each with its grant status from the
 * grants the Access page lists. Every app keeps its card when nothing is
 * granted, so the grid is never empty. Shown only to an OWNER or ADMIN, the
 * only roles that can read grants.
 */
export function AppSettingsOverview({ organizationId }: AppSettingsOverviewProps) {
  const t = useTranslations("appSettings.overview");
  const { data: grantsResponse, isLoading, isError, refetch } = useAppGrants(organizationId);
  const config = useRuntimeConfig();
  const appIds = useMemo(
    () => GRANTABLE_APP_IDS.filter((appId) => isAppDeployed(appId, config)),
    [config]
  );

  const grantCountOf = useMemo(() => {
    const counts = new Map<string, number>();
    for (const grant of grantsResponse?.data ?? []) {
      counts.set(grant.app, (counts.get(grant.app) ?? 0) + 1);
    }
    return counts;
  }, [grantsResponse]);

  if (isLoading) return <TableLoading label={t("loading")} />;
  if (isError && !grantsResponse) return <OrganizationLoadError onRetry={() => void refetch()} />;

  return (
    <div className="grid gap-4 md:grid-cols-2">
      {appIds.map((appId) => {
        const grantedApp = GRANTED_APP_OF[appId];
        return (
          <AppSettingsCard
            key={appId}
            organizationId={organizationId}
            appId={appId}
            grantCount={grantedApp ? (grantCountOf.get(grantedApp) ?? 0) : 0}
          />
        );
      })}
    </div>
  );
}
