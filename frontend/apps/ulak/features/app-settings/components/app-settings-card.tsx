"use client";

import { useTranslations } from "next-intl";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { APP_MARKS, type ObaAppId } from "@oba/shared/constants/apps";
import { Badge } from "@oba/ui/sky/badge";
import { Button } from "@oba/ui/sky/button";
import { Card, CardContent, CardHeader } from "@oba/ui/sky/card";
import { ACCESS_HREF } from "../lib/app-catalog";
import { KazanSettingsSummary } from "./kazan-settings-summary";

interface AppSettingsCardProps {
  organizationId: string;
  appId: ObaAppId;
  /** How many grants of the organization give this app; zero means not granted. */
  grantCount: number;
}

/**
 * One app on the app settings overview, in the card of the Access page's
 * grant list: the app's mark and name with its grant status, who it is
 * granted to or the way to grant it, then a summary of its settings.
 */
export function AppSettingsCard({ organizationId, appId, grantCount }: AppSettingsCardProps) {
  const t = useTranslations("appSettings.overview");
  const tApps = useTranslations("apps");
  const Mark = APP_MARKS[appId];
  const isGranted = grantCount > 0;

  return (
    <Card className="gap-0 py-0">
      <CardHeader className="border-b py-3 [.border-b]:pb-3">
        <div className="flex items-center gap-2">
          <Mark className="h-5 w-auto shrink-0" />
          <h2 className="min-w-0 flex-1 truncate text-sm">{tApps(`${appId}.name`)}</h2>
          <Badge variant={isGranted ? "secondary" : "outline"}>
            {isGranted ? t("granted") : t("notGranted")}
          </Badge>
        </div>
      </CardHeader>
      <CardContent className="flex flex-col gap-3 py-4">
        {isGranted ? (
          <p className="text-muted-foreground text-sm">{t("grantedTo", { count: grantCount })}</p>
        ) : (
          <div className="flex flex-wrap items-center justify-between gap-3">
            <p className="text-muted-foreground text-sm">{t("ownersOnly")}</p>
            <Button asChild variant="outline" size="sm">
              <Link href={ACCESS_HREF}>{t("grantAccess")}</Link>
            </Button>
          </div>
        )}
        <div className="border-t pt-3">
          <AppSettingsSummary organizationId={organizationId} appId={appId} isGranted={isGranted} />
        </div>
      </CardContent>
    </Card>
  );
}

/**
 * The settings of the app, or a note that it has none yet. An app with a
 * settings page in `SETTINGS_HREF_OF` gets its summary here.
 */
function AppSettingsSummary({
  organizationId,
  appId,
  isGranted,
}: {
  organizationId: string;
  appId: ObaAppId;
  isGranted: boolean;
}) {
  const t = useTranslations("appSettings.overview");

  switch (appId) {
    case "kazan":
      return <KazanSettingsSummary organizationId={organizationId} showAccessLink={isGranted} />;
    default:
      return <p className="text-muted-foreground text-sm">{t("noSettings")}</p>;
  }
}
