"use client";

import { useTranslations } from "next-intl";
import { useSession } from "next-auth/react";
import { Building, ShieldOff } from "lucide-react";
import { ACCOUNT_LINKS } from "@oba/shared/constants/apps";
import { hasApp } from "@oba/shared/features/organizations/lib/app-access";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { GrantedApp, type UserMe } from "@oba/shared/features/users/schema";
import { Button } from "@oba/ui/sky/button";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";

/**
 * Whether Chat is closed in the selected organization: true only for a loaded
 * membership that does not grant Chat. A selected organization that is not
 * among the memberships (a stale default) stays open, and the API decides.
 */
export function isChatClosed(organizationId: string | null, me: UserMe | undefined): boolean {
  if (!organizationId || !me) return false;
  const organization = me.organizations?.find((org) => org.id === organizationId);
  return organization !== undefined && !hasApp(organization, GrantedApp.CHAT);
}

/**
 * Renders the page only when Chat can serve it. Every space, channel and
 * message belongs to an organization, and the API refuses every Chat call
 * without one or in an organization that does not grant Chat, so the gate
 * says why instead of a page of error states. It sits inside the content
 * area, so the top bar stays and the user can switch organization.
 */
export function AppAccessGate({ children }: { children: React.ReactNode }) {
  const t = useTranslations("organizationGate");
  const tAccess = useTranslations("noAppAccess");
  const { data: session, status } = useSession();
  const organizationId = useOrganizationId();
  const { data: meResponse } = useGetMe();

  if (status === "authenticated" && !session?.user?.defaultOrganizationId) {
    return (
      <GateScreen
        icon={<Building className="text-primary h-12 w-12" aria-hidden="true" />}
        title={t("title")}
        description={t("description")}
        action={t("action")}
      />
    );
  }

  if (isChatClosed(organizationId, meResponse?.data)) {
    return (
      <GateScreen
        icon={<ShieldOff className="text-primary h-12 w-12" aria-hidden="true" />}
        title={tAccess("title")}
        description={tAccess("description")}
        action={tAccess("openAccount")}
      />
    );
  }

  return <>{children}</>;
}

function GateScreen({
  icon,
  title,
  description,
  action,
}: {
  icon: React.ReactNode;
  title: string;
  description: string;
  action: string;
}) {
  return (
    <div className="flex min-h-full items-center justify-center p-4 py-16">
      <div className="w-full max-w-md space-y-6 text-center">
        <div className="flex justify-center">
          <div className="border-primary/40 border border-dashed p-4">{icon}</div>
        </div>
        <div className="space-y-2">
          <h1 className="text-foreground text-2xl font-bold tracking-tight">{title}</h1>
          <p className="text-muted-foreground text-sm">{description}</p>
        </div>
        <Button asChild>
          <a href={ACCOUNT_LINKS.profile}>{action}</a>
        </Button>
      </div>
    </div>
  );
}
